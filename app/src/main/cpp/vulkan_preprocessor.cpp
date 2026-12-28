#include <jni.h>
#include <vulkan/vulkan.h>
#include <cstring>
#include <mutex>
#include <vector>

#include "resize_pair_spv.h"

namespace {
uint32_t findMemoryType(VkPhysicalDevice physicalDevice, uint32_t filter, VkMemoryPropertyFlags flags) {
    VkPhysicalDeviceMemoryProperties properties{};
    vkGetPhysicalDeviceMemoryProperties(physicalDevice, &properties);
    for (uint32_t index = 0; index < properties.memoryTypeCount; ++index) {
        if ((filter & (1u << index)) != 0 &&
            (properties.memoryTypes[index].propertyFlags & flags) == flags) {
            return index;
        }
    }
    return UINT32_MAX;
}

struct Buffer {
    VkBuffer buffer = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
};

class VulkanResizePair {
public:
    bool initialize() {
        VkApplicationInfo appInfo{VK_STRUCTURE_TYPE_APPLICATION_INFO};
        appInfo.pApplicationName = "SuperFrame";
        appInfo.applicationVersion = 1;
        appInfo.pEngineName = "SuperFrame";
        appInfo.engineVersion = 1;
        appInfo.apiVersion = VK_API_VERSION_1_0;

        VkInstanceCreateInfo instanceInfo{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
        instanceInfo.pApplicationInfo = &appInfo;
        if (vkCreateInstance(&instanceInfo, nullptr, &instance_) != VK_SUCCESS) return false;

        uint32_t deviceCount = 0;
        if (vkEnumeratePhysicalDevices(instance_, &deviceCount, nullptr) != VK_SUCCESS || deviceCount == 0) return false;
        std::vector<VkPhysicalDevice> devices(deviceCount);
        vkEnumeratePhysicalDevices(instance_, &deviceCount, devices.data());
        for (VkPhysicalDevice device : devices) {
            uint32_t familyCount = 0;
            vkGetPhysicalDeviceQueueFamilyProperties(device, &familyCount, nullptr);
            std::vector<VkQueueFamilyProperties> families(familyCount);
            vkGetPhysicalDeviceQueueFamilyProperties(device, &familyCount, families.data());
            for (uint32_t family = 0; family < familyCount; ++family) {
                if ((families[family].queueFlags & VK_QUEUE_COMPUTE_BIT) != 0) {
                    physicalDevice_ = device;
                    queueFamily_ = family;
                    break;
                }
            }
            if (physicalDevice_ != VK_NULL_HANDLE) break;
        }
        if (physicalDevice_ == VK_NULL_HANDLE) return false;

        float priority = 1.0f;
        VkDeviceQueueCreateInfo queueInfo{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
        queueInfo.queueFamilyIndex = queueFamily_;
        queueInfo.queueCount = 1;
        queueInfo.pQueuePriorities = &priority;
        VkDeviceCreateInfo deviceInfo{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
        deviceInfo.queueCreateInfoCount = 1;
        deviceInfo.pQueueCreateInfos = &queueInfo;
        if (vkCreateDevice(physicalDevice_, &deviceInfo, nullptr, &device_) != VK_SUCCESS) return false;
        vkGetDeviceQueue(device_, queueFamily_, 0, &queue_);

        VkCommandPoolCreateInfo poolInfo{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        poolInfo.queueFamilyIndex = queueFamily_;
        poolInfo.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
        if (vkCreateCommandPool(device_, &poolInfo, nullptr, &commandPool_) != VK_SUCCESS) return false;

        VkShaderModuleCreateInfo shaderInfo{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
        shaderInfo.codeSize = kResizePairSpvSize;
        shaderInfo.pCode = kResizePairSpv;
        if (vkCreateShaderModule(device_, &shaderInfo, nullptr, &shader_) != VK_SUCCESS) return false;

        VkDescriptorSetLayoutBinding bindings[2]{};
        for (uint32_t index = 0; index < 2; ++index) {
            bindings[index].binding = index;
            bindings[index].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
            bindings[index].descriptorCount = 1;
            bindings[index].stageFlags = VK_SHADER_STAGE_COMPUTE_BIT;
        }
        VkDescriptorSetLayoutCreateInfo layoutInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
        layoutInfo.bindingCount = 2;
        layoutInfo.pBindings = bindings;
        if (vkCreateDescriptorSetLayout(device_, &layoutInfo, nullptr, &descriptorLayout_) != VK_SUCCESS) return false;

        VkPushConstantRange pushRange{};
        pushRange.stageFlags = VK_SHADER_STAGE_COMPUTE_BIT;
        pushRange.size = sizeof(uint32_t) * 4;
        VkPipelineLayoutCreateInfo pipelineLayoutInfo{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
        pipelineLayoutInfo.setLayoutCount = 1;
        pipelineLayoutInfo.pSetLayouts = &descriptorLayout_;
        pipelineLayoutInfo.pushConstantRangeCount = 1;
        pipelineLayoutInfo.pPushConstantRanges = &pushRange;
        if (vkCreatePipelineLayout(device_, &pipelineLayoutInfo, nullptr, &pipelineLayout_) != VK_SUCCESS) return false;

        VkPipelineShaderStageCreateInfo stageInfo{VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO};
        stageInfo.stage = VK_SHADER_STAGE_COMPUTE_BIT;
        stageInfo.module = shader_;
        stageInfo.pName = "main";
        VkComputePipelineCreateInfo pipelineInfo{VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO};
        pipelineInfo.stage = stageInfo;
        pipelineInfo.layout = pipelineLayout_;
        if (vkCreateComputePipelines(device_, VK_NULL_HANDLE, 1, &pipelineInfo, nullptr, &pipeline_) != VK_SUCCESS) return false;

        VkDescriptorPoolSize poolSize{};
        poolSize.type = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
        poolSize.descriptorCount = 2;
        VkDescriptorPoolCreateInfo descriptorPoolInfo{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
        descriptorPoolInfo.flags = VK_DESCRIPTOR_POOL_CREATE_FREE_DESCRIPTOR_SET_BIT;
        descriptorPoolInfo.maxSets = 1;
        descriptorPoolInfo.poolSizeCount = 1;
        descriptorPoolInfo.pPoolSizes = &poolSize;
        if (vkCreateDescriptorPool(device_, &descriptorPoolInfo, nullptr, &descriptorPool_) != VK_SUCCESS) return false;
        return true;
    }

    ~VulkanResizePair() {
        if (device_ != VK_NULL_HANDLE) vkDeviceWaitIdle(device_);
        if (descriptorPool_ != VK_NULL_HANDLE) vkDestroyDescriptorPool(device_, descriptorPool_, nullptr);
        if (pipeline_ != VK_NULL_HANDLE) vkDestroyPipeline(device_, pipeline_, nullptr);
        if (pipelineLayout_ != VK_NULL_HANDLE) vkDestroyPipelineLayout(device_, pipelineLayout_, nullptr);
        if (descriptorLayout_ != VK_NULL_HANDLE) vkDestroyDescriptorSetLayout(device_, descriptorLayout_, nullptr);
        if (shader_ != VK_NULL_HANDLE) vkDestroyShaderModule(device_, shader_, nullptr);
        if (commandPool_ != VK_NULL_HANDLE) vkDestroyCommandPool(device_, commandPool_, nullptr);
        if (device_ != VK_NULL_HANDLE) vkDestroyDevice(device_, nullptr);
        if (instance_ != VK_NULL_HANDLE) vkDestroyInstance(instance_, nullptr);
    }

    bool available() const { return pipeline_ != VK_NULL_HANDLE; }

    bool resize(const uint8_t* first, const uint8_t* second, size_t inputBytes,
                uint32_t sourceWidth, uint32_t sourceHeight,
                uint32_t targetWidth, uint32_t targetHeight,
                std::vector<uint8_t>* output) {
        if (first == nullptr || second == nullptr || output == nullptr || !available()) return false;
        std::lock_guard<std::mutex> lock(resizeMutex_);
        const size_t outputBytes = static_cast<size_t>(targetWidth) * targetHeight * 4 * 2;
        Buffer input{};
        Buffer result{};
        if (!createBuffer(inputBytes * 2, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, &input) ||
            !createBuffer(outputBytes, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, &result)) {
            destroyBuffer(input);
            destroyBuffer(result);
            return false;
        }
        void* mapped = nullptr;
        if (vkMapMemory(device_, input.memory, 0, inputBytes * 2, 0, &mapped) != VK_SUCCESS) {
            destroyBuffer(input); destroyBuffer(result); return false;
        }
        std::memcpy(mapped, first, inputBytes);
        std::memcpy(static_cast<uint8_t*>(mapped) + inputBytes, second, inputBytes);
        vkUnmapMemory(device_, input.memory);

        VkDescriptorSetAllocateInfo allocation{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
        allocation.descriptorPool = descriptorPool_;
        allocation.descriptorSetCount = 1;
        allocation.pSetLayouts = &descriptorLayout_;
        VkDescriptorSet descriptorSet = VK_NULL_HANDLE;
        if (vkAllocateDescriptorSets(device_, &allocation, &descriptorSet) != VK_SUCCESS) {
            destroyBuffer(input); destroyBuffer(result); return false;
        }
        auto freeDescriptorSet = [&]() {
            if (descriptorSet != VK_NULL_HANDLE) {
                vkFreeDescriptorSets(device_, descriptorPool_, 1, &descriptorSet);
                descriptorSet = VK_NULL_HANDLE;
            }
        };
        VkDescriptorBufferInfo inputInfo{input.buffer, 0, inputBytes * 2};
        VkDescriptorBufferInfo resultInfo{result.buffer, 0, outputBytes};
        VkWriteDescriptorSet writes[2]{};
        for (uint32_t index = 0; index < 2; ++index) {
            writes[index].sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET;
            writes[index].dstSet = descriptorSet;
            writes[index].dstBinding = index;
            writes[index].descriptorCount = 1;
            writes[index].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
        }
        writes[0].pBufferInfo = &inputInfo;
        writes[1].pBufferInfo = &resultInfo;
        vkUpdateDescriptorSets(device_, 2, writes, 0, nullptr);

        VkCommandBufferAllocateInfo commandAllocation{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        commandAllocation.commandPool = commandPool_;
        commandAllocation.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        commandAllocation.commandBufferCount = 1;
        VkCommandBuffer commandBuffer = VK_NULL_HANDLE;
        if (vkAllocateCommandBuffers(device_, &commandAllocation, &commandBuffer) != VK_SUCCESS) {
            freeDescriptorSet();
            destroyBuffer(input); destroyBuffer(result); return false;
        }
        VkCommandBufferBeginInfo beginInfo{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        if (vkBeginCommandBuffer(commandBuffer, &beginInfo) != VK_SUCCESS) {
            vkFreeCommandBuffers(device_, commandPool_, 1, &commandBuffer);
            freeDescriptorSet();
            destroyBuffer(input); destroyBuffer(result); return false;
        }
        vkCmdBindPipeline(commandBuffer, VK_PIPELINE_BIND_POINT_COMPUTE, pipeline_);
        vkCmdBindDescriptorSets(commandBuffer, VK_PIPELINE_BIND_POINT_COMPUTE, pipelineLayout_, 0, 1, &descriptorSet, 0, nullptr);
        uint32_t parameters[4] = {sourceWidth, sourceHeight, targetWidth, targetHeight};
        vkCmdPushConstants(commandBuffer, pipelineLayout_, VK_SHADER_STAGE_COMPUTE_BIT, 0, sizeof(parameters), parameters);
        vkCmdDispatch(commandBuffer, (targetWidth + 15) / 16, (targetHeight + 15) / 16, 1);
        VkBufferMemoryBarrier barrier{VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER};
        barrier.srcAccessMask = VK_ACCESS_SHADER_WRITE_BIT;
        barrier.dstAccessMask = VK_ACCESS_HOST_READ_BIT;
        barrier.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.buffer = result.buffer;
        barrier.offset = 0;
        barrier.size = outputBytes;
        vkCmdPipelineBarrier(commandBuffer, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
                             VK_PIPELINE_STAGE_HOST_BIT, 0, 0, nullptr, 1, &barrier, 0, nullptr);
        if (vkEndCommandBuffer(commandBuffer) != VK_SUCCESS) {
            vkFreeCommandBuffers(device_, commandPool_, 1, &commandBuffer);
            freeDescriptorSet();
            destroyBuffer(input); destroyBuffer(result); return false;
        }
        VkFenceCreateInfo fenceInfo{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        VkFence fence = VK_NULL_HANDLE;
        if (vkCreateFence(device_, &fenceInfo, nullptr, &fence) != VK_SUCCESS) {
            vkFreeCommandBuffers(device_, commandPool_, 1, &commandBuffer);
            freeDescriptorSet();
            destroyBuffer(input); destroyBuffer(result); return false;
        }
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &commandBuffer;
        VkResult submitResult = vkQueueSubmit(queue_, 1, &submit, fence);
        VkResult waitResult = submitResult == VK_SUCCESS ? vkWaitForFences(device_, 1, &fence, VK_TRUE, UINT64_MAX) : VK_ERROR_UNKNOWN;
        vkDestroyFence(device_, fence, nullptr);
        if (submitResult != VK_SUCCESS || waitResult != VK_SUCCESS) {
            vkFreeCommandBuffers(device_, commandPool_, 1, &commandBuffer);
            freeDescriptorSet();
            destroyBuffer(input); destroyBuffer(result); return false;
        }
        output->resize(outputBytes);
        if (vkMapMemory(device_, result.memory, 0, outputBytes, 0, &mapped) != VK_SUCCESS) {
            vkFreeCommandBuffers(device_, commandPool_, 1, &commandBuffer);
            freeDescriptorSet();
            destroyBuffer(input); destroyBuffer(result); return false;
        }
        std::memcpy(output->data(), mapped, outputBytes);
        vkUnmapMemory(device_, result.memory);
        vkFreeCommandBuffers(device_, commandPool_, 1, &commandBuffer);
        freeDescriptorSet();
        destroyBuffer(input);
        destroyBuffer(result);
        return true;
    }

private:
    bool createBuffer(VkDeviceSize size, VkBufferUsageFlags usage, Buffer* result) {
        VkBufferCreateInfo info{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
        info.size = size;
        info.usage = usage;
        info.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
        if (vkCreateBuffer(device_, &info, nullptr, &result->buffer) != VK_SUCCESS) return false;
        VkMemoryRequirements requirements{};
        vkGetBufferMemoryRequirements(device_, result->buffer, &requirements);
        uint32_t memoryType = findMemoryType(physicalDevice_, requirements.memoryTypeBits,
                                             VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        if (memoryType == UINT32_MAX) {
            vkDestroyBuffer(device_, result->buffer, nullptr);
            result->buffer = VK_NULL_HANDLE;
            return false;
        }
        VkMemoryAllocateInfo allocation{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        allocation.allocationSize = requirements.size;
        allocation.memoryTypeIndex = memoryType;
        if (vkAllocateMemory(device_, &allocation, nullptr, &result->memory) != VK_SUCCESS) {
            vkDestroyBuffer(device_, result->buffer, nullptr);
            result->buffer = VK_NULL_HANDLE;
            return false;
        }
        if (vkBindBufferMemory(device_, result->buffer, result->memory, 0) != VK_SUCCESS) {
            vkFreeMemory(device_, result->memory, nullptr);
            vkDestroyBuffer(device_, result->buffer, nullptr);
            result->memory = VK_NULL_HANDLE;
            result->buffer = VK_NULL_HANDLE;
            return false;
        }
        return true;
    }

    void destroyBuffer(Buffer& buffer) {
        if (buffer.buffer != VK_NULL_HANDLE) vkDestroyBuffer(device_, buffer.buffer, nullptr);
        if (buffer.memory != VK_NULL_HANDLE) vkFreeMemory(device_, buffer.memory, nullptr);
        buffer = {};
    }

    VkInstance instance_ = VK_NULL_HANDLE;
    VkPhysicalDevice physicalDevice_ = VK_NULL_HANDLE;
    VkDevice device_ = VK_NULL_HANDLE;
    VkQueue queue_ = VK_NULL_HANDLE;
    uint32_t queueFamily_ = 0;
    VkCommandPool commandPool_ = VK_NULL_HANDLE;
    VkShaderModule shader_ = VK_NULL_HANDLE;
    VkDescriptorSetLayout descriptorLayout_ = VK_NULL_HANDLE;
    VkPipelineLayout pipelineLayout_ = VK_NULL_HANDLE;
    VkPipeline pipeline_ = VK_NULL_HANDLE;
    VkDescriptorPool descriptorPool_ = VK_NULL_HANDLE;
    std::mutex resizeMutex_;
};

VulkanResizePair& runner() {
    static VulkanResizePair instance;
    static bool initialized = instance.initialize();
    (void) initialized;
    return instance;
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_superframe_processing_VulkanPreprocessor_00024VulkanNativeBridge_nativeIsAvailable(
    JNIEnv*, jclass) {
    // The singleton is initialized lazily and remains alive for the process lifetime.
    return runner().available() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_example_superframe_processing_VulkanPreprocessor_00024VulkanNativeBridge_resizePair(
    JNIEnv* env, jclass, jbyteArray firstArray, jbyteArray secondArray,
    jint sourceWidth, jint sourceHeight, jint targetWidth, jint targetHeight) {
    if (firstArray == nullptr || secondArray == nullptr || sourceWidth <= 0 || sourceHeight <= 0 ||
        targetWidth <= 0 || targetHeight <= 0) return nullptr;
    const jsize firstLength = env->GetArrayLength(firstArray);
    const jsize secondLength = env->GetArrayLength(secondArray);
    const size_t expected = static_cast<size_t>(sourceWidth) * sourceHeight * 4;
    if (static_cast<size_t>(firstLength) != expected || static_cast<size_t>(secondLength) != expected) return nullptr;
    std::vector<uint8_t> first(expected);
    std::vector<uint8_t> second(expected);
    env->GetByteArrayRegion(firstArray, 0, firstLength, reinterpret_cast<jbyte*>(first.data()));
    env->GetByteArrayRegion(secondArray, 0, secondLength, reinterpret_cast<jbyte*>(second.data()));
    std::vector<uint8_t> output;
    if (!runner().resize(first.data(), second.data(), expected, sourceWidth, sourceHeight,
                         targetWidth, targetHeight, &output)) return nullptr;
    jbyteArray result = env->NewByteArray(static_cast<jsize>(output.size()));
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(output.size()), reinterpret_cast<const jbyte*>(output.data()));
    return result;
}
