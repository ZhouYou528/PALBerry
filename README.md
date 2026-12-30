# PALBerry · BlackBerry OS 7

[当前 OTA 安装页](https://palberry.berry-slug-3696.chatgpt.site/) · [直接打开 JAD](https://palberry.berry-slug-3696.chatgpt.site/latest.jad) · [Wi-Fi 安装工具](https://palberry.berry-slug-3696.chatgpt.site/PALBerry-WiFi.zip) · [操作说明](START.txt)

## 游戏数据包放在哪里？

**黑莓内置存储路径**　`Device/PALBerry/PAL_DOS.zip`

1. 在黑莓上打开 **文件 → 文件夹 → 设备**（Files → File Folders → Device）。选择内置存储，避开 Media Card（存储卡）和 Documents（文档）。
2. 在 Device 下直接新建 `PALBerry` 文件夹，已有就直接打开。将自备的 DOS 游戏数据包原样复制进去，文件名为 `PAL_DOS.zip`。**不要解压**，也不要多套一层文件夹或存成 `PAL_DOS.zip.zip`。
3. 在当前 OTA 版启动器按 **G** 直接进入游戏，出现文件权限提示时允许读取。需要核对数据包时，在启动游戏前按 **H → C → C**（高级功能 → 资源管理 → 检查资源包）。正常游玩无需先导入。

程序读取的完整地址为 `file:///store/home/user/PALBerry/PAL_DOS.zip`。安装包不含游戏数据。更新应用时保留原数据包。

## 仓库中的旧版 0.1.4

下文记录本分支的 PALBerry014 地图测试版。旧版与当前 OTA 版使用相同的数据包路径，按键和支持的功能不同。

PALBerry 是面向 BlackBerry Bold 9900 的 Java ME 实验项目。0.1.4 能从个人 DOS 版数据加载地图，在 640×480 屏幕上以 2 倍像素显示 320×200 视口。0.1.4 支持地图浏览和性能测试，角色移动、事件、战斗和存读档尚未实现。

### 0.1.4 地图测试版操作

1. 若使用 [GitHub 历史发布包](https://github.com/ZhouYou528/PALBerry/releases)，先核对应用名为 PALBerry014。若已从当前 OTA 安装页安装 PALBerry，请按上方步骤操作。
2. 只想试运行可按 **P**。浏览地图需要自行准备 DOS 版资源。把 ZIP 存到手机内置设备存储的 `Device/PALBerry/PAL_DOS.zip`，允许应用访问文件。无需 SD 卡。
3. 首次按 **I** 导入，等到显示 OK 和文件数。已有成功导入的 Data 目录时直接按 **M**，程序会尝试打开编号最高且含 READY.TXT 的目录。
4. **WASD** 或方向键移动视角，**B / N** 切换上一张和下一张，**M** 返回。**H** 帮助，**Q** 退出。

如果手机无法打开 HTTPS 站点，可用发布包中的局域网工具。解压后在 Mac 运行 `bash Start.command`，其他平台安装 Python 3 后运行 `python3 serve.py`。把终端显示的临时地址输入同一家庭 Wi-Fi 下的手机浏览器即可。可选择自己的 ZIP，下载时会自动提供标准文件名。局域网 HTTP 没有加密，请只在可信网络中使用并在完成后按 Ctrl+C 关闭。

仓库、安装页及发布包均不提供游戏数据、音乐、存档或 SDK。请勿提交个人资源或包含资源的截图。页面配图来自程序生成的演示场景。仅在按 U 时调用系统浏览器打开公共更新地址，程序不上传文件。

## 地图与验证范围

地图读取器使用 MAP、GOP 和 PAT，支持 YJ_1 解码、RLE 图块和双层绘制。文件格式参考 [SDLPAL](https://github.com/sdlpal/sdlpal) 的 yj1.c、map.c 和 palcommon.c。应用本身使用 Java ME 实现。当前使用第 0 组调色板和固定起始镜头，部分地图中心可能仅有地面，按方向键可继续查看。已测 DOS 数据的 1 至 225 号中有 223 张非空地图，浏览时跳过 168 和 171。

使用独立数据在桌面验证了这 223 张地图的解码，并在 640×480 MicroEmulator 中验证导入、打开地图、平移和来回切图。0.1.4 的安装流程、读盘速度、显示及浏览器兼容性仍待实体 9900 验证。

## 维护 OTA 安装页

本地构建应用后，使用 Node.js 20+ 执行以下步骤。暂存脚本只选取同一构建的 JAD、COD、JAR 和版本号。站点使用单个 Worker，页面无需客户端 JavaScript。

```sh
python3 ota/stage.py
node ota/build.mjs
python3 tests/wifi.py
```

部署生成的 `ota/dist/server/index.js` 到安装页所在的 Worker 服务，依次检查首页、/latest.jad 及其相对路径引用的 COD。/latest.json 提供版本和 COD 的 SHA-256。换版时 GitHub Release 和站点需要分别更新。

## 滚动缓存与动态对象

主画面按 A，约 20 至 30 秒后会显示完整结果。目标画布为 640×480。按 P 可以体验用程序生成的帆船场景，按 WASD 移动，空格切换滚动和固定镜头。F 在 8、24、0 个灯笼之间循环。试航按约 30 FPS 限速，正式对照测试不限速。没有外置存储要求。

本版沿用 0.1.1 验证过的内置用户目录 file:///store/home/user/PALBerry/，新报告使用第一个空闲编号。A 不会读取 ZIP。R 回看最近一次自动报告，结果页按 S 可以再次保存。退出会清除尚未保存的结果。安装文件单独放进 PALBerry014 文件夹。请先按 Q 退出旧程序，两版共用报告和导入目录，避免同时操作文件。

## 独立安装

- VERSION 是应用标识的唯一来源。0.1.4 生成 PALBerry014 模块、PALBerry014 套件名、pb014.PALBerry 入口、pb014.png 图标和 pb014.zip 自测资源。JAD、COD、JAR 文件名均以模块名为前缀。
- 构建时在 build 目录生成 BuildInfo.java 与 packages.map。ProGuard 将所有 pb 类和引用映射到版本独有的包名，包括预编译的 Cibyl 类和内部类。源码保持原包名。编译会检查模块名、签名需求、依赖、COD 长度及校验值。
- 将 VERSION 改为另一个三段版本号再构建，可生成下个独立模块。各段取 0 至 255，禁止前导零。若有一段不止一位，段与段以 x 隔开。重复使用同一版本号仍会命中同一模块。不同版本共享内置存储上的 PALBerry 目录。
- 安装时检查应用名。本版名为 PALBerry014，上一版为 PALBerry013。手机若提示覆盖旧名，请取消。独立打包不能保证特定设备不提示重启。

## 从源码构建

验证环境为 Linux x86-64、OpenJDK 21（含 jdk.compiler）和 Python 3。建议使用 Python 3.10+。在本目录运行以下命令。

```sh
python3 build.py --fetch --test
python3 tests/run.py --emu --fetch
```

第一条命令使用 ECJ 编译 CLDC 1.1 字节码，由 ProGuard 做 Micro Edition 预校验，再由 RAPC 构建安装包并运行核心测试。第二条命令用 MicroEmulator 和 JSR-75 实现运行 JAD 指向的 JAR，在 build 下创建模拟的内置用户目录，测试不需要任何 SD 卡。程序内无需 Python，手机也无需安装 Java 开发工具。

首次使用 --fetch 会把 build.py 中列出的构建工具下载到 .deps。ECJ 和 ProGuard 取自 Maven Central，RAPC 和 net_rim_api.jar 来自社区维护的 [bb-rpac 仓库固定提交](https://github.com/HanikLZ/bb-rpac/tree/e4db775a1ecfe84f89f8b4b821346ab02e4eaa24)。模拟器来自 Maven Central。构建脚本按 SHA-256 校验版本。可事先将对应版本放入 PB_DEPS 环境变量指定的目录，然后省略 --fetch 离线构建。第三方依赖各自的使用条款仍适用。本项目没有改动手机签名或者系统安全设置。

输出在 dist/PALBerry014 目录。RAPC 会写入时间戳，重新构建后 COD 和 JAD 可能不同。请使用同一轮生成的三个文件。本版只支持单一 COD，出现分片或额外的强制签名要求时构建会失败，避免误发不完整的包。

桌面共存检查可在安装模拟器依赖后运行。传入两个或更多 JAD 的路径，保留同目录依赖文件。测试在同一个 JVM 中加载各入口并分别执行 CPU 与 ZIP 自测。它不能替代手机安装器。

```sh
python3 tests/peers.py /path/to/old/PALBerry.jad dist/PALBerry014/PALBerry014.jad
```

## 代码导读

| 目录或类 | 作用 |
| --- | --- |
| bb/pb/PALBerry、Bench | MIDlet 生命周期、按键队列、前后台暂停、屏幕和自动测试 |
| bb/pb/DeviceFiles | JSR-75 文件读写、回读报告、按批次创建导入目录 |
| src/pb/Dashboard、Scene | 画面、测试状态、调色板与按列展开 |
| bb/pb/RenderLab、src/pb/FrameStats | 六种 2 倍绘制模式、试航、帧时直方图和分段耗时 |
| bb/pb/Terrain、Lanterns | 环形背景缓存与四幅透明灯笼图 |
| src/pb/Bundle、Inflate | ZIP 中央目录、流式解压、校验和导入事务 |
| src/pb/Kernel、CRunTime | 纯 Java 和 Cibyl 整数函数对照，以及极小的测试栈 |
| probe | 原始 C 函数、链接脚本、翻译后的 Jasmin 文本和已生成的单个 class |
| tests | 核心用例、模拟器按键和文件系统测试 |
| bb/pb/Atlas、src/pb/MapData | 读取已导入的 DOS 地图，按需生成图块，按两层绘制 |
| ota、wifi | 公开 OTA 页面与可选的局域网传送工具 |

## 性能测试怎么读

六项先正序再逆序，各项每轮预热 2 帧后持续测量至少 1500 毫秒。画面由程序合成，逻辑分辨率 320×200，放大到 640×400。静态天空、山水等索引数据已在内存中，横向每 320 像素循环。补入新列时会执行真实的调色板查找、放大和图像写入。按 A 的合成场景测试不计入地图读盘、解码或游戏逻辑。

| 模式 | 测试动作 | 用途 |
| --- | --- | --- |
| Cache | 缓存 640×400 整张画面，平移并循环显示 | 复测上版 Cache |
| Stream | 水平每帧移动 2 个逻辑像素，向 672×400 的环形缓存补入 16×200 的索引列 | 平均每 8 帧补入一次 |
| Plus8 和 Plus24 | 继续按 Stream 滚动，额外提交 8 或 24 个带透明区域、不同速度和动画相位的灯笼 | 观察精灵叠加代价，个别灯笼会移出视口 |
| Fast 和 Split | 同样 24 个灯笼，每帧横移 8 个逻辑像素。Fast 每两帧补 16×200，Split 每帧补 8×200 | 比较相同滚动速度下的峰值开销 |

- mean_fps 使用两轮帧数之和除以总时长。P95 用全部计时帧，含调度时间，按最近秩统计。超过 1000 ms 则显示 >1000。over33 和 over50 是总耗时超过相应毫秒数的帧数。
- columns 是累计补列次数。refill_frames 统计发生补列的帧。refill_avg_ms、refill_max_ms 统计这些帧的整帧耗时，refill_over50 统计其中超过 50 毫秒的帧数。首屏初始化在预热期间完成。
- prep 包括计算视口、索引转换和更新缓存。paint 包括背景复制、灯笼和船。flush 是 flushGraphics 的调用耗时。other 包含主动让出执行权。每项时长保留一位小数。
- 输入为内存中的循环背景。屏幕显示帧率、应用提交速度和完整游戏帧率含义不同。模拟器只验证运行路径与图像，毫秒时间精度可能使很快的帧显示为 0。
- ZIP OK 只代表内置 ZIP 检查通过。CPU 对照只覆盖一个整数函数。内存读数不能代表单个应用可以分配的上限。skipped 表示相关图像创建失败。
- 模拟器对五条路径分别比较 110 帧，覆盖边界、反向、跳跃和重置。再逐像素比较 Fast 和 Split 的 101 帧，并校验实际补列次数。文件测试覆盖旧报告和旧目录保留、损坏导入回滚、暂停及重试。

## 压缩包导入

0.1.4 地图测试版手动按 I 才读取 `file:///store/home/user/PALBerry/PAL_DOS.zip`。ZIP 内的资源允许有上层目录和文件名大小写差异。项目只按固定名称创建普通文件，不会执行或复制 ZIP 里的 EXE。必需的测试文件见 Bundle.DOS 的前 15 项。可选项包括声音和字库文件。当前不导入 .bin 光盘镜像、原有个人存档及不在列表中的文件。请单独备份已有存档。

- 只接受经典单卷 ZIP，采用 Store 或 Deflate。输入上限 512 MiB、单个选中文件上限 32 MiB、选中数据总上限 64 MiB、目录项最多 2048 个。
- 对照本地文件头和中央目录，校验所选条目的 CRC-32 和 MKF 偏移表，拒绝重复、异常路径及多个候选目录。表长、末尾偏移和条目清单均为本版的测试假设，个别发行版可能不同。
- 每次写到全新目录，最后写入完整的 READY.TXT。出错时尽力删除本次创建的内容。旧目录和源 ZIP 保持不动。没有充足空间或意外关机时可能需要手动清理未完成的目录。
- ZIP OK 仅表示通过两个自制条目的内置测试。内置存储写入权限和实际资源兼容性需单独测试。

## 重建 Cibyl 测试类

内置 probe/Cibyl.class 仅有 390 字节，由本项目的 probe.c 生成。常规构建不需要安装交叉编译器。可选的重新生成流程使用 [Cibyl](https://github.com/SimonKagstrom/cibyl/tree/9b4c303838a81c91e4b0227155be7bc39aa182f5) 的独立 xcibyl-translator、Clang 19、LLD 19、Jasmin Sable 2.5 和 CUP。

```sh
CIBYL_TRANSLATOR=/path/to/xcibyl-translator ./probe/regenerate.sh
python3 build.py --test
```

如编译器不在 PATH，指定 CLANG、LLD、JASMIN_CP。脚本只适用于当前无系统调用的 C 函数。重新生成后检查输出的 start(IIIII)I 接口，并运行 10,200 组结果对照。
