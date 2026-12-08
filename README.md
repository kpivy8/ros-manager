# RouterOS 时间管理 V1.3
主界面副标题：la专用。仅 RouterOS 7.x，原生 API TCP 8728，无 SSL。Android 8.0+，Kotlin / Jetpack Compose。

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
