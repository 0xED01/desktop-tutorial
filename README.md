# 观息

看见呼吸，也看见自己。一款离线的中文正念冥想 Android 应用。

- 89 门原创课程、107 节不同时长的练习，含 30 天计划
- 神经网络情感语音，逐句标注情绪与静默，预先录制并内置
- 16 种环境音与音乐自由混合，说话时自动让位
- 静坐计时、心情与日记、成长统计、本地备份
- 不注册、不联网、无广告，记录只保存在手机里

技术：Kotlin · Jetpack Compose · Media3 · Room · DataStore · AGSL

## 构建

用 Android Studio 打开根目录，或：

```bash
./gradlew :app:testDebugUnitTest      # 逻辑、数据、播放引擎、内容与截图测试
./gradlew :app:assembleRelease        # app/build/outputs/apk/release/
```

需要 JDK 17 以上、Android SDK 36。正式签名写在根目录的 `keystore.properties`（不入库）：`storeFile`、`storePassword`、`keyAlias`、`keyPassword`。没有这个文件时使用调试签名。

## 目录

| 路径 | 内容 |
|---|---|
| `app/` | 应用源码、测试与全部内置素材 |
| `content/courses/` | 课程文案（唯一源头） |
| `content/timelines/` | 每节课的逐句时间轴与导演参数 |
| `tools/voice/` | 语音批量生成与质检 |
| `tools/audio/` | 环境音制作与人声编码 |
| `tools/art/` | 场景与封面绘制 |
| `docs/` | 文档 |

## 文档

- [使用说明](docs/使用说明.md)
- [课程编辑与新增说明](docs/课程编辑与新增说明.md)
- [音频素材来源与授权说明](docs/音频素材来源与授权说明.md)
- [测试报告](docs/测试报告.md)

观息是日常练习工具，不能替代医疗或心理治疗。
