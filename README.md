# TuxunLED

TuxunLED 是一款极简的免费开源手电筒 App，只做 Android。

- 一键开关手机闪光灯
- 无广告、无联网、无账号，不收集任何数据
- 只需要相机权限（用来打开闪光灯，不会拍照）

## 双版本

- **TuxunLED**（`com.tuxunled.android`）：现代版，Android 10 及以上
- **TuxunLED 老系统版**（`com.tuxunled.android.legacy`）：适配 Android 5.0 及以上老设备，界面更简单，功能与现代版保持一致

## 构建

```sh
./gradlew :app:assembleRelease
./gradlew :legacy:assembleRelease
```

需要 JDK 17。

## 开源协议

GPLv3，见 [LICENSE](LICENSE)。
