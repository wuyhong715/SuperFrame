# 第一个 Beta 发布门禁

审计基线是提交 `51971d5`，审计时间为 2026-12-28。结论是当前版本可以作为 Qualcomm 旗舰机的内部技术 Beta，暂不具备直接对外分发条件。

## 结论

| 发布形态 | 结论 | 说明 |
| --- | --- | --- |
| 内部技术 Beta | 有条件通过 | 允许手动安装模型包，在指定 Qualcomm 旗舰机验证 MediaProjection、SR 和 VFI 接口 |
| 对外用户 Beta | 暂不通过 | 需要签名产物、真实模型交付、真机稳定性数据和明确的实验版告知 |
| Google Play Beta | 暂不通过 | 还需要 Play signing、数据安全表单、隐私政策、崩溃诊断和兼容性测试 |

## 已通过门禁

- `:app:testDebugUnitTest` 通过
- `:app:lintRelease` 通过，没有 Error 级问题
- `:app:assembleRelease` 通过，Vulkan native 库编译了 `arm64-v8a`、`armeabi-v7a`、`x86` 和 `x86_64`
- Release APK 静态分析确认包名、版本和 MediaProjection 前台服务权限正确
- NPU→GPU 选择逻辑、VFI 双帧管线、Vulkan CPU fallback 和模型导入失败降级路径已实现

## 阻塞项

### P0 发布阻塞

1. **没有签名发布产物**

   当前产物是 `app-release-unsigned.apk`。它不能作为测试人员的安装包，也不能上传到 Play Console。需要配置独立的 Beta keystore 或 Play App Signing，并在 CI 中通过环境变量注入，不要把密码和 keystore 提交到仓库。

2. **没有默认模型交付机制**

   APK 不包含 QuickSRNetLarge，也没有网络下载器。首次启动时没有 P0 模型会进入原始帧演示模式。内部 Beta 可以通过文件选择器手动导入 `quicksrnetlarge.tflite`，对外 Beta 需要受控模型下载、版本清单、SHA-256 和失败重试体验。

3. **没有真实设备闭环**

   当前环境没有 Android 真机。尚未证明 Qualcomm NPU 委托覆盖率、Vulkan 运行时可用性、端到端 30→60 帧率、温升、功耗、长时间稳定性和 Android 14 单 App 窗口捕获行为。

### P1 发布前必须完成

1. RIFE v4.6、RIFE v4.22-lite 和 IFRNet-S 的真实 LiteRT 部署包还没有进入模型交付目录。当前代码只提供固定 shape、W8A8 和 ANVIL residual 契约。
2. 短片录制和导出尚未实现。当前版本只支持本 App 内实时预览。
3. 没有自动崩溃收集、性能日志和用户反馈入口。内部 Beta 至少需要可导出的设备、模型、后端和延迟日志。
4. 没有完成第三方模型、Qualcomm runtime 和模型再分发许可审查。
5. Beta 版本已经标记为 `versionName 0.1.0-beta01`。正式发布前仍需确认 `versionCode` 没有与现有分发渠道冲突。

## 建议的最小 Beta 范围

第一版只面向 Qualcomm Snapdragon 8 Gen 3 或更新旗舰机，限定 Android 14+，先发布“实时预览技术 Beta”。默认使用 QuickSRNetLarge，VFI 作为实验开关。暂不承诺中端机、所有 Android 10 设备、录制导出或稳定 60 FPS。

通过以下门槛后再扩大分发范围：

- 10 台目标设备完成安装、授权、停止、旋转和后台恢复测试
- 30 分钟连续运行无崩溃，记录 p95 延迟、丢帧率、温度和内存
- NPU 主图覆盖率达到 95% 以上，GPU fallback 可用
- 30→60 端到端中位延迟小于 33.3 ms，或者明确关闭 VFI 并将版本定位为 SR-only Beta
- 签名 APK 可重复构建，SHA-256 记录在发布说明中

## 已验证命令

```bash
./gradlew --no-daemon --no-parallel --max-workers=1 :app:testDebugUnitTest
./gradlew --no-daemon --no-parallel --max-workers=1 :app:lintRelease
./gradlew --no-daemon --no-parallel --max-workers=1 :app:assembleRelease
```

构建工具最大堆内存保持为 2G。真实 NPU、Vulkan 和热稳定性结论必须来自目标 Android 真机，不能由本地 JVM 测试替代。
