# 0.1.0 发布签名

Release 签名密钥必须保存在仓库外，并通过环境变量注入。`app/build.gradle.kts` 会在四个变量齐全时启用签名配置，同时打开 v1、v2、v3，关闭 v4 旁签名文件生成。

```bash
export SUPERFRAME_KEYSTORE=/secure/path/SuperFrame-release.p12
export SUPERFRAME_KEYSTORE_PASSWORD='从安全凭据存储读取'
export SUPERFRAME_KEY_ALIAS=superframe
export SUPERFRAME_KEY_PASSWORD="$SUPERFRAME_KEYSTORE_PASSWORD"

./gradlew --no-daemon --no-parallel --max-workers=1 :app:assembleRelease

/opt/codex/android-sdk-final/build-tools/36.0.0/apksigner verify \
  --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

发布前必须看到以下三行均为 `true`

```text
Verified using v1 scheme (JAR signing): true
Verified using v2 scheme (APK Signature Scheme v2): true
Verified using v3 scheme (APK Signature Scheme v3): true
```

不要把 keystore、密码、临时 password 文件或签名后的 APK 放进 Git。密钥轮换会导致已安装版本无法通过 Android 更新校验，除非使用 Android 签名密钥轮换流程和 signing lineage。
