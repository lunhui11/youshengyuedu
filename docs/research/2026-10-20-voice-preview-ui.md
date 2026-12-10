# 音色试听与界面优化：GitHub 调查

调查日期：2026-10-20。范围：Android / Kotlin / Compose，保留现有内置 AISHELL3 + ONNX Runtime 与系统 / MultiTTS 两条朗读路径；不安装依赖，不上传网盘。

## 结论

音色试听不缺少声音插件，而是缺少可取消的试听控制器与可见入口。建议直接复用现有推理与播放能力，系统引擎用 Android 原生 `TextToSpeech`；界面继续用已有 Material3。为几秒短试听再引入跨平台 TTS 封装或波形/音频处理框架，收益小于生命周期、音频焦点和体积成本。此为基于下列原始来源及项目现状的工程判断。

## 候选比较

| 方案 | 许可证 / 本次维护核查 | 离线与增量体积 | 适合本项目吗 |
| --- | --- | --- | --- |
| Android 原生 TextToSpeech | AOSP；系统 API 持续提供 | 不增加第三方库；离线能力取决于已安装引擎与 voice | 推荐用于系统 / MultiTTS；有 `getVoices`、`setVoice`、`speak`、`stop`、`shutdown`，无需插件。[API](https://developer.android.com/reference/android/speech/tts/TextToSpeech)、[源代码](https://android.googlesource.com/platform/frameworks/base/+/master/core/java/android/speech/tts/TextToSpeech.java) |
| Microsoft ONNX Runtime Android | MIT；仓库非归档，2026-10-20 有推送 | 已有依赖与本地模型，复用不再添加模型或运行时；官方支持移动端本地推理 | 推荐用于内置 AISHELL3，同一 speaker ID、rate、pitch 生成短句再播放。[仓库](https://github.com/microsoft/onnxruntime)、[移动端文档](https://onnxruntime.ai/docs/tutorials/mobile/) |
| TextToSpeechKt | MIT；非归档，最后推送 2026-01-24 | 新增 Kotlin Multiplatform TTS / Compose 包；不附送中文模型；下载字节量未实测 | 功能覆盖 voice / rate / pitch / coroutine 完成等待，但现有 Android-only 路径已覆盖，不能解决“缺声音”问题；不建议此次引入。[仓库与用法](https://github.com/Marc-JB/TextToSpeechKt)、[仓库元数据](https://api.github.com/repos/Marc-JB/TextToSpeechKt) |
| Compose AudioWaveform | Apache-2.0；非归档，最后推送 2023-08-06 | 新增 JitPack 依赖，需自行提供振幅数据；不是播放器 | 适合真实音频波形编辑，不是短试听必要组件。本项目用进度/加载/播放状态足够。[仓库](https://github.com/lincollincol/compose-audiowaveform)、[元数据](https://api.github.com/repos/lincollincol/compose-audiowaveform) |
| Amplituda | Apache-2.0 + FFmpeg LGPL-2.1 第三方组件 | 增加原生音频处理依赖；具体 APK 增量未实测 | 为装饰波形引入解码框架不划算，不建议引入。[作者仓库及许可证说明](https://github.com/lincollincol/Amplituda) |
| AndroidX Compose Material3 | Apache-2.0；非归档，2026-10-20 有推送 | 已在项目中，无需增加 UI 框架 | 推荐卡片、列表、搜索、底部音色选择面板与统一主题。[GitHub 源码](https://github.com/androidx/androidx)、[底部面板文档](https://developer.android.com/develop/ui/compose/components/bottom-sheets) |
| Google Material Symbols | Apache-2.0；非归档，最后推送 2026-10-09 | 只复制少量 XML vector 资源，无整库/网络运行依赖 | 推荐播放、暂停、音量、收藏、导入、设置等少量图标；保留版权许可。官方现已建议下载单个 XML，不使用旧整套 Material Icons 依赖。[仓库](https://github.com/google/material-design-icons)、[许可证](https://github.com/google/material-design-icons/blob/master/LICENSE)、[Compose 官方建议](https://developer.android.com/develop/ui/compose/graphics/images/material) |

维护时间来自 GitHub 官方公开 API `pushed_at`，不是稳定性承诺，也不是 Maven 发版时间。没有依据 star 数判断质量。未安装上述新依赖，未实测其 APK 体积；“增量为零”仅指复用已有依赖而不新增第三方运行时。

## 建议交互与实现边界

1. 用可搜索音色列表替换 174 项窄下拉菜单：编号/真实名称、当前选中态、独立“试听/停止”、可明确区分“试听”和“应用”。不要凭编号杜撰男女/温柔/专业等未经试听确认的标签。
2. 固定短中文试听文案，显示“准备声音 / 试听中 / 已停止 / 失败原因”。先点击试听后再选用，试听不能改小说进度。
3. 内置试听复用本地模型；系统试听使用独立 TTS 对象并选中实际 voice。选择音色、切换引擎、关闭面板、离开界面时取消旧任务，防止旧回调导致串音。
4. 试听开始前暂停正文并保存当前位置；结束后不擅自重新开读。避免试听与后台阅读争抢音频焦点或同时发声。实现时按现有服务接口控制，不绕过已有队列 generation 校验。
5. 统一书架、阅读页、设置页的背景、卡片、留白、按钮层级。阅读正文保持舒适行距，大字可用；播放按钮大于装饰图标，交互目标至少 48dp；底部面板支持长列表滚动与窄屏。
6. 如展示跃动条，标注为播放状态而不是伪造真实波形。短试听不需要 FFmpeg、音频可视化框架或另一套 TTS 模型。

## 现有代码核查

`app/build.gradle.kts` 已依赖 Material3 1.4.0、ONNX Runtime Android 1.23.2。`ui/App.kt` 的内置音色仍是 `DropdownMenu` 的 174 项选择；系统引擎已经创建 `TextToSpeech` 来枚举 voices。因此本次最合适的是补完产品交互和安全试听，不切换推理后端或为了新 UI 升级所有依赖。

本调查仅写研究笔记，不改产品代码、不声称手机验收通过。
