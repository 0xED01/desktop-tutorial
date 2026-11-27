# 数独大师 (Sudoku Master) · Android

一款原生 Kotlin + Jetpack Compose 编写的专业数独游戏，完全离线、无广告、安装包约 1 MB。

**直接安装：** [`release/SudokuMaster-1.0.0.apk`](release/SudokuMaster-1.0.0.apk)（Android 8.0+）

| 首页 | 对局 | 讲解式提示 | 深色模式 |
|---|---|---|---|
| ![](screenshots/01_home.png) | ![](screenshots/02_game.png) | ![](screenshots/03_hint.png) | ![](screenshots/05_game_dark.png) |

## 核心特性

- **真正的难度评级**：题目由随机终盘中心对称挖洞生成，每题保证唯一解；再用模拟人类思路的逻辑求解器解题，按所需最难技巧评级
  - 简单/中等：仅需唯一数
  - 困难：区块排除、显性数对
  - 专家：隐性数对、三数组、X-Wing、XY-Wing、剑鱼
  - 大师：以上 12 种技巧都解不开的题
- **讲解式提示**：不只给答案，还告诉你用了什么技巧、为什么（如“在第2宫中，数字4只能放在R1C6”），并高亮相关区域；若盘面有错会先指出错误
- **每日挑战**：同一天所有玩家同一道题，难度按星期轮换
- 笔记模式、一键填写候选数、填数后自动清理笔记、无限撤销/重做
- 实时错误检查（可关）、3 次错误上限与“再给一次机会”、规则冲突始终标红
- 相同数字 / 行列宫高亮，数字剩余计数，填满自动隐藏
- 完成行/列/宫/数字时的闪光动画，通关彩带动画，触感反馈
- 暂停时遮挡棋盘，切到后台自动暂停并存档，随时继续
- 各难度统计：胜率、最佳/平均用时、无错通关、连胜
- 浅色 / 深色 / 跟随系统主题
- 预生成题目缓存，新局秒开

## 构建

```bash
./gradlew assembleRelease      # 输出 app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest    # 生成器/求解器测试 + Robolectric 全流程截图测试
```

需要 JDK 17+ 与 Android SDK 35。发布版目前使用调试签名，方便直接安装；如需上架应用商店，请在 `app/build.gradle.kts` 中换成自己的签名配置。

## 代码结构

```
engine/   Sudoku.kt（位运算回溯求解器）· LogicSolver.kt（12 种人类技巧）· Generator.kt
game/     GameViewModel.kt（对局状态、撤销、提示、计时、统计）
data/     Store.kt（设置、统计、存档、题目缓存）
ui/       BoardView.kt（Canvas 绘制棋盘）· GameScreen · HomeScreen · 统计/设置
```
