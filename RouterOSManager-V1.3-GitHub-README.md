# RouterOS 时间管理 V1.3
主界面副标题：老婆治儿子专用。仅 RouterOS 7.x，原生 API TCP 8728，无 SSL。Android 8.0+，Kotlin / Jetpack Compose。

## 构建
需要 JDK 17、Gradle 8.9、Android SDK Platform 35、Build Tools 35.0.0。首次构建需联网下载依赖。可在 Android Studio 打开本目录同步工程，或 Debian 13 命令行执行：

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
sdkmanager 'platforms;android-35' 'build-tools;35.0.0' 'platform-tools'
sdkmanager --licenses
```

### 方法一：使用 PATH 中的 Gradle 8.9

将已安装的 Gradle 8.9 加入 PATH，然后在工程根目录执行：

```bash
export PATH="/opt/gradle/gradle-8.9/bin:$PATH"
gradle --version
./build-release.sh
```

### 方法二：指定已有 Gradle 路径

```bash
find ~/.gradle /opt /usr/local -type f -name gradle 2>/dev/null
export GRADLE_BIN="/实际路径/gradle-8.9/bin/gradle"
"$GRADLE_BIN" --version
./build-release.sh
```

### 方法三：生成 Gradle Wrapper（长期推荐）

在工程根目录（包含 `build.gradle.kts` 的目录）执行。推荐锁定项目原定版本 Gradle 8.9：

```bash
gradle wrapper --gradle-version 8.9 --distribution-type bin
```

如果系统没有全局 `gradle` 命令，可以使用已有的 Gradle 可执行文件生成 Wrapper。例如本机已安装 9.9.3 时：

```bash
export GRADLE_BIN="$HOME/.gradle/wrapper/dists/gradle-9.9.3-bin/190gi9k6l4f1fob4sut7oct5/gradle-9.9.3/bin/gradle"
"$GRADLE_BIN" wrapper --gradle-version 8.9 --distribution-type bin
```

注意：以上命令使用 9.9.3 启动 Wrapper 生成任务，但生成的 Wrapper 指向 8.9。如果 9.9.3 在配置本工程时出现 AGP/Kotlin 兼容性错误，请改用 Gradle 8.9 执行生成命令。

成功后将生成：

```text
gradlew
gradlew.bat
gradle/wrapper/gradle-wrapper.jar
gradle/wrapper/gradle-wrapper.properties
```

然后执行：

```bash
chmod +x gradlew build-release.sh
./gradlew --version
./build-release.sh
```

首次运行 Wrapper 会按配置自动下载 Gradle 8.9（需要网络）。之后会复用本地缓存。`build-release.sh` 会优先使用可执行的 `./gradlew`，无需再设置 `GRADLE_BIN`，也无需修改脚本。建议将上述四个 Wrapper 文件随工程源码一起保存。不要将签名密码提交到版本库。

脚本首次生成本地 release.jks 签名文件，输入至少 6 字符的密码。请备份密钥和密码，以便以后升级 APK。输出 `app/build/outputs/apk/release/app-release.apk`。安装可用 `adb install -r app/build/outputs/apk/release/app-release.apk`。若虚拟机内存不足，可增加 swap 或内存；工程已限制 Gradle worker 数为 2。

## RouterOS 设置
已有 Weekend-Block 规则和 weekend-only 地址列表是前提，本 APP 不创建或改变其时间条件。建议仅局域网/VPN 使用。非 SSL API 明文传送密码。

```routeros
/ip service enable api
/user group add name=weekend-manager policy=read,write,api
/user add name=weekend-app group=weekend-manager password="请自行替换"
```

可按实际网络限制 API 来源，例如 `/ip service set api address=192.168.2.0/24`，注意这会覆盖现有允许地址范围；不要在远程管理时贸然执行。RouterOS write 权限不只限于指定规则。确保防火墙允许可信管理终端访问 TCP 8728。

首次打开输入地址、端口、账号、密码、规则注释关键词和地址列表名称。读取成功后加密保存；再次打开自动读取。DHCP 读取错误会显示警告。设置页面可以清除凭证。

## 操作
- 总览：全局停用/恢复匹配注释关键词的 filter 规则，显示实际规则时间及状态。暂停一直有效，须手动恢复。
- 设备：手动添加 IPv4 或从 DHCP 租约多选添加，显示备注、主机名和 MAC。点击记录可启用、停用、修改备注、删除。全选/反选后可批量启停/删除。仅删除需要二次确认。动态地址列表记录只读。DHCP 租约只读。
- 刷新：顶部刷新按钮重新连接读取；操作完成后重新读取。状态是最近一次读取结果，不是实时订阅。通信断开时应刷新确认，不盲目重复修改。
- 只管理指定 IPv4 地址列表，不防止设备改 IP 或使用 IPv6。原 RouterOS FastTrack、WAN 与时间规则配置仍需正确。

## V1.1 自动清理 Connection Tracking
- 全局恢复、单台/批量启用限制、手动/DHCP 单台或批量新增：确认至少一项修改成功后，自动清理一次所有当前 IPv4 connection tracking 记录。若修改响应因网络断开而丢失，也尝试清理一次，并显示修改结果未确认。
- 停用、删除、修改备注、刷新、全部重复添加、明确全部被拒绝：不清理。
- 等效 RouterOS CLI：`/ip firewall connection remove [find]`。API 使用独立连接读取 `.id`，逐条删除本次读取的连接，尽可能把清理用 API 自身连接放在最后。由于连接持续建立和过期、NAT 或 API 自身断开，无法保证清理结束时连接表为空。中断时显示已确认数量和未确认提示，不自动重复清理。清理失败不会撤销已成功的规则修改。
- 操作结束后使用新 API 连接刷新状态，失败最多再尝试两次（仅重试读取，不重放修改或清理）。不增加确认弹窗。
- 清理影响所有终端，下载、SSH、VPN、游戏及管理连接均可能中断。只针对 `/ip firewall connection`，不额外操作 IPv6 专用规则或其他配置。
- 升级安装需沿用 V1.0 的 `release.jks` 及密码；版本号 1.1、versionCode 2，应用 ID 不变。

## 测试及限制
`./test-api.sh` 使用本地 Kotlin/JVM 和模拟 TCP 服务测试 API 编解码、登录、规则筛选、全局启停、DHCP 关联、单条启停、添加、重复检测、删除和 trap 错误恢复，以及 V1.1 清理触发条件、批量仅一次、部分成功、全部拒绝、自身连接最后删除、清理断线和重新连接不重放。测试输出见 TEST-RESULT.txt。
当前交付环境没有 Android SDK、Gradle，且无法解析下载服务器域名；未能构建 APK，Compose UI、Keystore 及真实 RouterOS 7.x 未进行运行验证。未验证实际批量修改、真实连接表清理及 Android 自动刷新重试的路由器端行为。工程没有 Gradle wrapper 二进制，建议使用本地 Gradle 8.9。也可设置 GRADLE_BIN 指向已有 Gradle（例如 9.9.3），但该版本与原 AGP/Kotlin 组合未验证兼容。原方案的下拉刷新改为顶部刷新按钮；时间展示使用实际规则文本而非周时间图。权限验证为读取验证，不预先执行写操作。

## V1.2 更新
设备管理列表、设备详情及 DHCP 添加列表显示 DHCP 主机名（DHCP Comment）。无 Comment 时保持原主机名；无主机名但有 Comment 时显示（Comment）。防火墙地址列表备注仍独立显示，不修改 DHCP 租约。保留 V1.1 连接清理逻辑与 Gradle Wrapper 编译说明。

## V1.3 更新
- 总览全局状态：全部规则启用时绿色；已禁用、部分启用、未知或未找到规则时使用默认文字颜色。
- 设备管理：非动态记录启用时绿色（包括设备启用但全局暂停），停用及动态只读记录使用默认文字颜色。浅色主题绿色 #2E7D32，深色主题绿色 #81C784。
- 版本 1.3，versionCode 4。沿用原 release.jks 和签名密码。仅修改 UI 状态颜色及总览禁用文案，不改变 API 或规则逻辑。Android UI 未实际构建验证。

## GitHub Actions 自动编译、签名及发布（V1.3）

将完整工程上传到 GitHub 仓库根目录，确保 `.github/workflows/build.yaml` 已提交到默认分支及要构建的分支。Workflow 使用 `ubuntu-26.04`、Temurin JDK 17、Gradle 8.9、Android SDK 35 和 Build Tools 35.0.0；无需提交 Gradle Wrapper。Gradle 缓存自动管理。编译前使用 Kotlin 2.0.21 运行 `test-api.sh`，失败则停止。CI 与本地 `build-release.sh` 独立，不修改 APP 版本号。

### 1. 配置签名 Secrets

GitHub 仓库 → Settings → Secrets and variables → Actions → New repository secret。

| Secret | 必填 | 内容 |
|---|---|---|
| `ANDROID_KEYSTORE_BASE64` | 是 | 完整 PKCS#12 文件 Base64 |
| `ANDROID_KEYSTORE_PASSWORD` | 是 | 密钥库密码 |
| `ANDROID_KEY_ALIAS` | 是 | 私钥别名 |
| `ANDROID_KEY_PASSWORD` | 否 | 私钥密码；未配置或为空时使用密钥库密码 |

Debian 下生成 Base64：

```bash
base64 -w 0 release.p12 > keystore-base64.txt
# 如果此前使用本工程本地生成的 PKCS12 release.jks：
base64 -w 0 release.jks > keystore-base64.txt
keytool -list -v -storetype PKCS12 -keystore release.jks
```

选择上述两个 Base64 命令之一。复制文本文件全部内容到对应 Secret，不要提交证书、Base64 文件、密码到仓库；配置后删除临时 Base64 文件。升级已有 APP 必须使用原签名证书，不能另建证书。部分 PKCS12 工具不支持独立私钥密码，请以实际证书为准。仓库签名 Secrets 只能在可信分支/标签和可信贡献者环境使用；建议设置分支/标签保护。Base64 不是加密。

### 2. 手动编译并发布

进入 Actions → Build and release APK → Run workflow，在 GitHub 自带的 Branch 下拉框选择目标分支，点击 Run workflow。编译验签后上传 Artifacts，并自动创建 Release。比如分支 `main` 的实际 checkout SHA 前十位为 `8a7b6c5d4e`：

- Git 标签与 Release 标题：`main-8a7b6c5d4e`。
- APK：`RouterOSManager-main-8a7b6c5d4e.apk`。
- SHA256 文件：同 APK 名追加 `.sha256`。

分支名含 `/` 等非 ASCII 字母数字、点、下划线、连字符时，文件名及自动创建的标签会将连续不符合条件的字符替换为 `-`；Release 标题保留原分支名。手动选择已有标签时则保留原标签。已存在标签必须指向实际构建 commit，否则停止发布，不强制移动标签。

### 3. 推送标签自动发布

```bash
git tag v1.3
git push origin v1.3
```

请使用尚未存在的新标签。原标签 `v1.3` 保持不变，Release 标题为 `v1.3-8a7b6c5d4e`（SHA 以实际检出的 commit 为准）；APK 为 `RouterOSManager-v1.3-8a7b6c5d4e.apk`。普通分支 push 与 PR 不触发。手动构建生成的标签由 GITHUB_TOKEN 创建，正常情况下不会触发第二次 push workflow。

### 4. 下载、验签及失败处理

- Actions 本次运行 Summary 底部的 Artifacts 可下载签名 APK 及 SHA256 文件，保留 30 天（受仓库策略限制）。
- Releases 页面同样提供 APK 和 SHA256 文件。新 Release 自动生成更新日志；同名标签重跑时更新现有 Release 附件及标题，保留原更新日志。不移动已有标签。
- CI 先构建未签名 APK，使用 zipalign 对齐、apksigner PKCS12 签名并验签，核对 APK 签名证书 SHA256 与密钥库指定别名的证书一致，再生成 APK 校验文件。签名临时目录通过 shell trap 清理，证书仅在签名步骤使用；不上传证书或未签名 APK。
- Release 任务在构建、验签、上传均成功后运行，重新验证 APK 文件 SHA256；只使用内置 GITHUB_TOKEN，不需要 PAT。仅发布任务授予 `contents: write`。仓库/组织策略或标签规则可能拒绝发布，届时检查 Release 任务日志；已上传的 Artifacts 仍可下载。
- 同一 Git ref 的工作流串行执行，正在执行的构建不主动取消。GitHub concurrency 可能替换尚在排队的重复运行。
- 下载后可在文件所在目录执行 `sha256sum -c *.apk.sha256` 检查完整性。签名证书指纹可在 Actions Summary 查看。
- 若编译任务提示存在 `release.jks`，请确认未提交本地签名文件；不要将私钥放入仓库。若 APK 编译失败，检查 Build unsigned Release APK 日志；若 Release 未创建，检查 Publish or update GitHub Release 步骤和仓库权限。

本次只新增 CI 工作流及说明；未执行真实 GitHub Actions，也未使用真实签名凭证，首次运行需要验证实际 APK 构建与发布。
