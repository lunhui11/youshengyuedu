# 声阅 0.6.0 离线音色升级

用户已批准将 AISHELL3 low 默认声音替换为 Kokoro v1.1-zh。此为现有合成后端的小范围替换，不改书库数据库或 TXT 存储结构，不添加联网权限、不上传小说。

## 实现

- 直接 ONNX Runtime（0.6.0 为 1.23.2，0.6.1 为 1.25.1）+ 项目 Kotlin 中文词典前端；不集成 sherpa / eSpeak / Python / FST，不引入其原生依赖链。
- 24 kHz，100 个中文音色：55 女、45 男。索引 0..99 映射模型 sid 3..102；前三个英语声音不开放。音色代码和性别来自模型元数据，启动时验证映射；没有伪造御姐/少女等风格标注，保留个人标签及独立试听。
- 原始导出权重 325,631,784 字节，音色文件 53,790,720 字节。SHA-256 清单随资产分发；首次使用复制到私有 noBackup 目录并校验。后续打开仍校验本地文件。首次加载需要时间和额外存储。
- 内置旧设置迁移到 Kokoro 第一个中文女声，并恢复自然音调，保留速度、书库与阅读位置。旧角色声音 ID 不再当作新模型编号使用；可在角色页重新选择。系统/MultiTTS 选项仍然可用。
- 沿用有界合成队列、连续 AudioTrack、音频焦点、前后台服务和旧回调隔离；句内小块保持可视段落进度。中文正文空白直接忽略，标点仍保留自然停顿。
- 普通数字和日期为项目简化规则，英语字母采用中文拼读；不是完整的上游 Python/Misaki 前端。复杂多音字仍可能不准，未收录汉字明确提示切换引擎，不静默省略。
- 旧 AISHELL3 代码与资产暂保留，用于回归测试和后续排查；不再是默认播放后端，也不作为静默降级路径。旧安装包保留于 outputs。

## 来源与许可证

- [原始模型 Apache-2.0](https://huggingface.co/hexgrad/Kokoro-82M-v1.1-zh)
- [配套 ONNX/词典/音色文件](https://huggingface.co/csukuangfj/kokoro-multi-lang-v1_1/tree/914313412b607d95400bcd12446233fbd1248801)
- [模型输入与 style 行结构参考](https://github.com/k2-fsa/sherpa-onnx/blob/master/sherpa-onnx/csrc/offline-tts-kokoro-model.cc)
- [官方声音与 Android 示例](https://k2-fsa.github.io/sherpa/onnx/tts/all/Chinese-English/kokoro-multi-lang-v1_1.html)

官方有 Android 实现并不等于本设备已通过实时性能测试。电脑端实际合成：固定公开短文，zf_001 / zf_023 / zf_083，约 5.65–6.1 秒音频，生成约 1.6 秒；这是电脑结果，不是手机性能承诺。未证明达到商业有声书的表现力，听感以用户试听为准。
