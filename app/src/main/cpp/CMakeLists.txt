cmake_minimum_required(VERSION 3.22.1)
project(superframe_vulkan)

add_library(superframe_vulkan SHARED vulkan_preprocessor.cpp)

find_library(log-lib log)
find_library(vulkan-lib vulkan)

target_compile_features(superframe_vulkan PRIVATE cxx_std_17)
target_compile_options(superframe_vulkan PRIVATE -Wall -Wextra -Wno-unused-parameter -Wno-missing-field-initializers)
target_link_libraries(superframe_vulkan ${log-lib} ${vulkan-lib})
