# SPD Maker 去中心化服务器列表与零门槛 NAT 打洞建房完整实现计划

> 本文档统一规划**服务端（游戏内主机 + Headless 无头服务器）**与**客户端（PC + Android）**两端能力，目标是在**零中心自建服务器（Serverless）**的前提下，同时支持：
> 1. **内网穿透（FRP / 域名映射）/ 公网直连 / 路由器端口转发 / IPv6** 一键上榜与内置「服务器列表」；
> 2. **几乎零门槛的 NAT 打洞建房**（STUN + IPv6 + UPnP + UDP/KCP 打洞 + Nostr 信令），普通宽带/手机玩家点一下即可公开建房；
> 3. **渐进式 UI 加载 + 两级本地缓存 + 双向防反射 DDoS 安全防线**。

---

## 一、强制工程约束（实现前必读）

1. **零新增外部 Maven 依赖**
   - `loader-android-aot/build.gradle` 在构建 `kernel-runtime.jar` 时，仅从 `mod-multiplayer.jar` 打包 `dev/spdmaker/mp/**/*.class`、`dev/spdmaker/mp/**/*.properties` 与 `io/netty/**/*.class`。
   - **所有新增能力必须用纯 Java 写在 `dev.spdmaker.mp.*` 下**（仅依赖 JDK 标准库 + 项目已引入的 `io.netty:netty-codec-http:4.1.141.Final`）。
   - **严禁引入** `jlibtorrent`、`libwebrtc`、`gson`、`bouncycastle` 等第三方重库或 native `.so`。
2. **Android D8 / API 兼容性红线**
   - 尽管 `gradle/pc-java.gradle` 配置了 `options.release = 11`，但 **Android D8 不向后兼容 Java 9+ 新增标准库 API**（参见 `loader-android-aot/build.gradle` 第 63 行关于 `Arrays.equals`/`mismatch` 的注释）。
   - **所有新增代码必须严格使用 Java 8 兼容标准库 API**：
     - 禁止：`List.of` / `Map.of` / `Set.of`、`String.isBlank` / `strip` / `repeat`、`Optional.isEmpty`、`Arrays.equals(byte[],int,int,...)`、`Arrays.mismatch`、`java.net.http.HttpClient`、`InputStream.readAllBytes`、`Files.readString` / `writeString`、`Path.of`。
     - 允许：`Collections.unmodifiable*`、`Paths.get`、`javax.net.ssl.SSLContext` + Netty `SslHandler`、`java.math.BigInteger`、`java.security.MessageDigest`、`java.nio.channels.*`、Netty `NioEventLoopGroup` / `NioDatagramChannel`。
3. **测试与构建红线（遵循 `AGENTS.md`）**
   - 仅运行编译测试和低开销本地单元测试（所有网络单测使用本地 loopback 或内存 Mock，不得依赖外网公网节点，**严禁启动 Android 模拟器或 Docker**）。
   - 全部完成后必须编译出 Android Debug APK（`./gradlew :loader-android-aot:assembleKernel`，产出 `build/phase2/spd-kernel-debug.apk`）供人工实测。
4. **保持既有功能 100% 向后兼容**
   - 现有 LAN 邀请码（`SPD1-...`）、手动输入 `tcp://` / `ws://` 直连、局域网/本地开房、`HeadlessRoom` 既有启动参数、存档恢复与联机同步逻辑不得回归。

---

## 二、整体架构设计

### 2.1 双轨发现 + 双模传输总览

```text
                        ┌─────────────────────────────────────────────┐
                        │             RoomScene / HeadlessRoom        │
                        └──────────────────────┬──────────────────────┘
                                               │
                 ┌─────────────────────────────┴─────────────────────────────┐
                 ▼                                                           ▼
   ┌───────────────────────────┐                               ┌───────────────────────────┐
   │     DiscoveryManager      │                               │    Transport Abstraction  │
   │  (两级缓存 + 渐进式管道)    │                               │  NettyTransport.Peer /    │
   ├───────────────────────────┤                               │  Listener / Endpoint      │
   │ 轨道A: Nostr 公共 Relays  │◄────(kind 25078 临时信令)────►├───────────────────────────┤
   │  - kind 30078 房间上榜    │                               │ 1. TCP / WebSocket (既有)  │
   │  - 原生支持 FRP 域名/IP   │                               │    + 无状态 Status 探活    │
   │  - 原生支持 IPv6 & P2P 房 │                               │ 2. UdpKcpTransport (新增)  │
   ├───────────────────────────┤                               │    - 单 UDP Socket 复用   │
   │ 轨道B: BT DHT + UDP Tracker│                              │    - STUN / UPnP / IPv6   │
   │  - BEP 5 + BEP 43 (ro:1)  │                               │    - 并发 UDP 打洞 + KCP   │
   │  - BEP 15 UDP Tracker 加速│                               │    - 可选 UDP 中继预留     │
   │  - 适用公网直连/端口映射   │                               └───────────────────────────┘
   └─────────────┬─────────────┘
                 │ 汇聚去重后的候选服务器
                 ▼
   ┌──────────────────────────────────────────┐
   │  AddressGuard (安全过滤) + TCP Status 探活 │
   │  - 仅对直连/FRP/DHT服做限流短连接校验       │
   │  - P2P 房刷列表绝不打洞，点击加入时才触发   │
   └──────────────────────────────────────────┘
```

### 2.2 网络场景覆盖矩阵

| 开服场景 | 推荐上榜轨道 | 连接通道 | 说明 |
| :--- | :--- | :--- | :--- |
| **普通宽带/手机一键建房（零配置）** | Nostr (`kind 30078`) | `UdpKcpTransport`（`LAN → IPv6 → UPnP → STUN UDP 打洞`） | 无需端口转发，STUN 自动自检并在严格 NAT 时给出温和提示 |
| **FRP / 内网穿透（公网 IP 或域名 ≠ 本机出口）** | Nostr (`kind 30078`) | TCP / WS 直连（可选 VPS 跑独立 BT Announcer 同步上 BT） | Nostr 自由 JSON 直接承载 FRP 域名与公网端口；BT 协议因源 IP 限制不从内网本机误发 |
| **公网服务器 / 家用路由器端口转发** | Nostr + BT DHT (`ro:1`, `implied_port=0`) + 公开 UDP Tracker | TCP / WS 直连（可同时开启 P2P UDP） | 双轨同时生效，本地监听端口可与公网端口不同 |
| **双对称 NAT 且无 IPv6（物理极限）** | Nostr (`kind 30078`) | 预留可选自定义 UDP Relay 转发，或引导填 FRP / 切网 | UI 前置清晰告知，绝不让玩家盲等超时 |

---

## 三、分模块详细设计与文件清单

### 模块 1：`mp-protocol`（协议扩展与地址兼容）

1. **`Wire.java`**（[Wire.java](file:///mnt/datas/workspace/spd-maker/mp-protocol/src/main/java/dev/spdmaker/mp/protocol/Wire.java)）
   - 新增两个轻量无状态探活包类型（编号接在现有 packet type 之后，不改动既有包 ID，保持协议清晰）：
     - `STATUS_QUERY`（Client → Server）：携带 `long nonce`（8 字节，用于计算 RTT）+ `int clientProtocolVersion`。
     - `STATUS_REPLY`（Server → Client）：携带：
       - `long nonce`（原样回显，校验归属与测 RTT）
       - `int protocolVersion`（`Wire.VERSION`）
       - `String gameVersion`（截断 ≤ 32）
       - `String roomName`（截断 ≤ 64，已清洗控制字符）
       - `Wire.Mode mode`（`GROUP` / `SPLIT`）
       - `int combatMode`（`SYNC=0` / `FLOW=1`）
       - `Wire.Phase phase`（`LOBBY` / `PLAYING` / `DEFEATED`）
       - `int playerCount`、`int maxPlayers`（`Wire.MAX_PLAYERS`）
       - `int requiredModCount`
       - `boolean p2pAvailable`
   - 对 `STATUS_REPLY` 做严格字节长度上限校验（总帧长 ≤ 1024 字节），防止恶意服务端发送超大畸形探活包。
2. **`RoomAddress.java`**（[RoomAddress.java](file:///mnt/datas/workspace/spd-maker/mp-protocol/src/main/java/dev/spdmaker/mp/protocol/RoomAddress.java)）
   - 保持现有 `SPD1-` 邀请码、IPv4、`host:port`、`tcp://`、`ws://.../spd` 行为不变。
   - 增强对 IPv6 字面量地址的支持：`tcp://[2001:db8::1]:8766`、`ws://[2001:db8::1]:8766/spd`、`[2001:db8::1]:8766`。
   - 支持解析内部 P2P 目标 URI：`p2p://<64位小写hex-pubkey>`（仅允许 64 位十六进制，无 path/query/fragment）。

---

### 模块 2：`mp-transport`（安全过滤 + 短连接探活 + 纯 Java KCP + NAT 打洞）

#### 2.1 `NettyTransport.java` 增强（[NettyTransport.java](file:///mnt/datas/workspace/spd-maker/mp-transport/src/main/java/dev/spdmaker/mp/transport/NettyTransport.java)）
- **解除 Status 探活对正式玩家槽位的挤占**：
  - 将当前写死的 `MAX_CLIENTS = 16` 适当提升传输层 TCP 连接上限（例如 `MAX_CONNECTIONS = 48`），把「最多 16 个正式连接 / 4 个玩家」的准入保留在 `RoomServer` 业务层；
  - 对未完成 `HELLO` 握手的连接增加短空闲超时（如 4 秒内无合法 `HELLO` 或 `STATUS_QUERY` 即断开），防止慢速连接占坑。
- **新增一次性探活工具 `NettyTransport.probe(URI remote, byte[] query, int timeoutMs, int maxReplyBytes)`**：
  - 建立 TCP 或 WebSocket 短连接，发一帧 `query`，收到第一帧回复（≤ `maxReplyBytes`）立即关闭连接并返回字节数组与 RTT（ms）；超时或异常迅速释放 EventLoop/Channel，支持共享轻量 `NioEventLoopGroup` 以免每次探活创建销毁线程。

#### 2.2 安全防护核心：`dev.spdmaker.mp.transport.nat.AddressGuard`
所有来自外部网络（Nostr / BT DHT / UDP Tracker / P2P 打洞候选）的目标地址，在发起任何连接或 UDP 发包前**必须**经过 `AddressGuard`：
- **DNS 解析后二次校验（防 DNS Rebinding / SSRF）**：对域名先解析出 `InetAddress`，禁止指向：
  - 回环 `127.0.0.0/8`、`::1`
  - 私有网段 `10.0.0.0/8`、`172.16.0.0/12`、`192.168.0.0/16`、`fc00::/7`（**仅在显式标记同局域网 LAN 候选且双方子网匹配时放行**）
  - 链路本地 `169.254.0.0/16`、`fe80::/10`
  - 未指定 `0.0.0.0/8`、`::`、组播、广播及保留段（CGNAT `100.64.0.0/10` 在非显式内网测试模式下拦截）。
- **端口白名单策略**：默认仅允许 `1024..65535`（拦截 `22/53/80/443` 等低位基础设施端口；若用户手动直连输入框输入则不受公共列表过滤限制）。
- **探活限流器**：
  - 同一公网 IP 在单轮发现中最多探测 **2 个端口**（防单受害 IP 刷百端口攻击）；
  - 全局 TCP 探活最大并发 **12**，单次连接超时 **2000ms**，失败不自动重试。

#### 2.3 纯 Java KCP 可靠传输与单 Socket 多路复用：`dev.spdmaker.mp.transport.kcp.*`
- **`KcpCore.java`**
  - 实现轻量、经过充分验证的 ARQ/KCP 子集（纯 Java，无原生依赖）：
    - 固定 24 字节头：`conv(4) | cmd(1) | frg(1) | wnd(2) | ts(4) | sn(4) | una(4) | len(4)`；
    - 支持 `CMD_PUSH`、`CMD_ACK`、`CMD_WASK`、`CMD_WINS`；
    - 快速重传（`fastresend=2`）、关闭 Nagle（`nodelay=true`）、保守 MTU `1200` 字节（兼容 IPv6/PPPoE/移动网避免 IP 分片）、发送/接收窗口 `64`；
    - 内置应用消息分片与重组（支持最大 `Wire.MAX_FRAME = 128KB` 的可靠消息帧，与 `NettyTransport` 帧契约完全一致）；
    - 连接空闲/心跳超时自动关闭（如 15 秒无任何收包触发 `closed(peer)`）。
- **`UdpKcpTransport.java`**
  - **严格单 UDP Socket 绑定**：同一个 `DatagramChannel`（支持双栈绑定，或在系统不支持单 Socket 双栈时维护成对 IPv4 + IPv6 Socket）同时承载：
    1. STUN 请求/响应包（通过 RFC 5389 Magic Cookie `0x2112A442` 识别）；
    2. 打洞握手包（4 字节魔数 `SPDP` = `0x53504450`）；
    3. KCP 会话数据包（4 字节魔数 `SPDK` = `0x5350444B` 后跟 `conv` 与 KCP 报文）；
    4. 预留的可选 UDP 中继封装包（4 字节魔数 `SPDR` = `0x53504452`）。
  - 对外完整实现 `NettyTransport.Endpoint`、`NettyTransport.Peer`、`NettyTransport.Listener`，使 `RoomServer` 与 `RoomClient` **无需修改核心业务状态机**即可透明运行在 UDP/KCP 之上。
  - 支持固定 `10~20ms` 定时驱动 `kcp.update(nowMs)`，并且关闭 `Endpoint` 时干净释放所有线程与 Socket。

#### 2.4 纯 Java 精简 ICE / NAT 穿透引擎：`dev.spdmaker.mp.transport.nat.*`
- **`StunClient.java`**
  - 实现 RFC 5389 Binding Request / Response 解析（支持 `XOR-MAPPED-ADDRESS` 与 `MAPPED-ADDRESS`，兼容 IPv4 与 IPv6）。
  - 内置多源免费国内/国际公共 STUN 列表（支持用户配置覆盖）：
    - `stun.miwifi.com:3478`、`stun.chat.bilibili.com:3478`、`stun.cloudflare.com:3478`、`stun.l.google.com:19302`、`stun.qq.com:3478`
  - **NAT 类型快速自检**：用同一个本地 UDP Socket 并发向 2 个不同公网 IP 的 STUN 探测：
    - 两个 STUN 返回相同公网端口 → 判定为 `CONE`（锥型 NAT，适合打洞）；
    - 返回不同公网端口 → 判定为 `SYMMETRIC`（对称型 NAT，纯 IPv4 难打洞，优先依赖 IPv6 或提示用户）；
    - 本地网卡 IP 直接等于 STUN 映射 IP → `OPEN`（公网直连）。
  - **NAT 映射保活**：房主建房期间每 `20 秒` 用同一 Socket 发送一次 STUN 保活请求，刷新 NAT 映射超时与端口变化检测。
- **`UpnpMapper.java`**
  - 纯 Java SSDP 多播发现家用路由器 IGD 设备，异步发起 `AddPortMapping`（带 2 秒短超时，失败静默忽略绝不阻塞建房），关房时尝试 `DeletePortMapping`。
- **`CandidateGatherer.java`**
  - 并行收集本端 4 类候选地址（带优先级与类型标签）：
    1. `LAN`：本机私有 IPv4 + 绑定端口；
    2. `IPV6`：本机全局单播公网 IPv6（过滤 `fe80::`、`fc00::/7`、`::1`）+ 绑定端口；
    3. `UPNP`：UPnP 映射成功的公网 `IPv4:Port`；
    4. `STUN`：STUN 反射得到的公网 `IPv4:Port`。
- **`UdpHolePuncher.java`**
  - **打洞握手协议（魔数 `SPDP`）**：
    - `PUNCH_SYN`：`magic(4) | type=1(1) | nonce(16) | conv(4)`（共 25 字节，无放大风险）
    - `PUNCH_ACK`：`magic(4) | type=2(1) | nonce(16) | conv(4)`（共 25 字节）
    - `PUNCH_COMMIT`：`magic(4) | type=3(1) | nonce(16) | conv(4)`（共 25 字节）
  - **双向竞速流程**：
    1. 客户端点击加入某 P2P 房间时，生成 16 字节随机 `nonce` 与本地 `conv`，收集己方候选地址，通过 Nostr 临时信令发送给房主；
    2. 房主收到合法签名信令后，回复己方最新候选地址（并校验并发打洞队列 ≤ 4，防洪）；
    3. 双方按 `LAN → IPV6 → UPNP → STUN` 优先级并发发送 `PUNCH_SYN`，每 `120ms` 一轮，**单候选地址最多发 15 个包（总超时 4.5 秒）**；
    4. 收到匹配 `nonce` 的 `PUNCH_SYN` 立即回 `PUNCH_ACK`；首个完成双向确认的路径立即发送 `PUNCH_COMMIT` 并锁定该 `InetSocketAddress`，移交 `UdpKcpTransport` 启动 KCP 会话！
- **`UdpRelayClient.java`（预留可选中继兜底）**
  - 预留轻量 `SPDR` UDP 中继客户端封装（当用户配置了可选自定义中继地址且直连打洞超时时，可降级经中继透传 KCP 报文，无配置则完全不启用）。

---

### 模块 3：`mod-multiplayer` — 去中心化发现层 `dev.spdmaker.mp.discovery.*`

#### 3.1 统一数据模型与编排
- **`ServerListing.java`**
  - 字段：`id`（去重键：`pubkey` 或 `host:port:transport`）、`name`、`host`、`port`、`transport`（`TCP` / `WS` / `P2P_KCP`）、`hostPubkey`（Nostr 房主公钥 hex，P2P 房必填）、`natHint`（`DIRECT` / `FRP` / `IPV6` / `P2P_CONE` / `P2P_STRICT`）、`gameVersion`、`protocolVersion`、`mode`、`combatMode`、`phase`、`playerCount`、`maxPlayers`、`requiredModCount`、`pingMs`、`verifyState`（`CACHED` / `UNVERIFIED` / `VERIFIED` / `OFFLINE`）、`sources`（位掩码：`CACHE|NOSTR|TRACKER|DHT`）、`updatedAtEpochSec`。
- **`DiscoveryProvider.java`**
  - 统一接口：`startDiscovery(DiscoveryListener)`、`stopDiscovery()`、`startPublish(PublishSpec)`、`updatePublish(PublishSpec)`、`stopPublish()`、`close()`。
- **`DiscoveryManager.java`**
  - 协调两级缓存 + 轨道 A（Nostr）+ 轨道 B（BT DHT + UDP Tracker）+ 限流 TCP Status 探活队列：
    1. **0ms**：立即读取 `DiscoveryCache` 中的历史在线服推送给 UI（标为 `CACHED`），并对其中直连/FRP 服立即发起 TCP Status 探活；
    2. **0.2~1s**：并行连 3~5 个 Nostr 公共 Relay 订阅 `kind 30078`（`since = now - 300`），同时并发 3~5 个公共 UDP Tracker 竞速查询；
    3. **1~10s**：加载本地 DHT Good Nodes 缓存执行 `get_peers`，持续增量补全去重；
    4. **差异化验证策略（防攻击关键）**：
       - **直连 / FRP / BT 发现的 TCP/WS 服**：通过 `AddressGuard` 后进入并发上限 12 的 TCP Status 探活池，校验通过后更新实时人数、房名、延迟并标记 `VERIFIED`；
       - **Nostr 上报的纯 P2P 房**：校验 Nostr Schnorr 签名 + 时间戳新鲜度（≤ 5 分钟）+ 字段合法性后直接展示为可加入项（显示 `P2P` 标签与 NAT 提示），**刷列表期间绝不发起打洞**；
    5. 维护本地拉黑列表（屏蔽指定 IP 或 `hostPubkey`），屏蔽条目永不展示也不探活。

#### 3.2 轨道 A：纯 Java Nostr 引擎（主力通道，支持 FRP + P2P 信令）
- **`MiniJson.java`**：轻量严格 JSON 解析/序列化器（限制最大深度 16、单消息 ≤ 64KB，防畸形 JSON 攻击）。
- **`Secp256k1Schnorr.java`**：
  - 纯 Java 实现 BIP-340 Schnorr 签名、验签与公钥推导（使用 `java.math.BigInteger` + `SHA-256`，完整支持 tagged hash `BIP0340/challenge`、`BIP0340/aux`、`BIP0340/nonce`）。
  - 必须通过 **BIP-340 官方标准测试向量** 单元测试验证。
- **`NostrClient.java`**：
  - 基于 Netty `WebSocketClientProtocolHandler` + JDK `SSLContext.getDefault()` + `SslHandler` 实现 `wss://` 连接（同时兼容 `ws://` 用于本地单元测试 Mock Relay）。
  - 支持多 Relay 并发连接、心跳保活、断线退避重连、`EVENT` 发布、`REQ`/`EOSE`/`CLOSE` 订阅。
  - 可选轻量 NIP-13 PoW（默认 0，若某 Relay 返回 `pow:` 要求则自动补算低难度如 8~12 bit 后重发）。
- **`NostrDiscoveryProvider.java`**：
  - **房间上榜事件（NIP-78 `kind 30078`）**：
    - Tags：`["d", roomUuid]`、`["t", "spd-maker-mp-v1"]`、`["expiration", String.valueOf(now + 300)]`
    - Content（JSON）：`name`, `mode`, `combat`, `phase`, `players`, `maxPlayers`, `mods`, `gameVer`, `protoVer`, `direct`（可选 `{host, port, transport, hint}`）, `p2p`（可选 `{nat, ipv6, relay}`）。
    - 每 `120 秒` 刷新一次事件覆盖续约；关房时发布 `{"offline": true}` 覆盖事件通知在线客户端立即移除。
  - **P2P 打洞信令事件（Ephemeral `kind 25078`）**：
    - Tags：`["p", targetPubkeyHex]`、`["t", "spd-maker-punch-v1"]`
    - Content（JSON）：`action`（`req` / `ack`）、`nonce`（32 hex）、`conv`（int）、`candidates`（数组 `[{type, ip, port}]`）。
    - 校验：严格验证发送者 Schnorr 签名 + `created_at` 与当前时间差 `≤ 60 秒` + 防重放 `nonce` 集合。
  - **内置默认公共 Relay 池**（8~12 个精选免费开放 Relay，支持用户配置追加/替换，且可由 `RoomPrefs` / 系统属性覆盖）。

#### 3.3 轨道 B：纯 Java BT Mainline DHT + 公共 UDP Tracker（兜底通道，支持公网/端口映射）
- **`Bencode.java`**：严格 Bencode 编解码器（深度限制 16、报文限制 64KB）。
- **`MainlineDhtClient.java`**：
  - 固定协议隔离 `info_hash`：
    - `INFO_HASH_TCP = SHA1("spd-maker-mp-v1:tcp")`
    - `INFO_HASH_WS  = SHA1("spd-maker-mp-v1:ws")`
  - **强制启用 BEP 43 Read-Only 模式（所有发出请求携带 `"ro": 1`）**：绝不响应外部节点发来的 `ping`/`find_node`/`get_peers`/`announce_peer`，彻底免疫 DHT 反射放大攻击并最小化 Android 耗电。
  - 实现轻量 Kademlia 迭代查找（`alpha = 3`, `k = 8`，单次发现总包预算上限控制）。
  - 服务器公告支持 `implied_port = 0` + `port = publicPort`（实现本地端口 ≠ 公网端口的路由器端口转发场景）。
  - **Good Nodes 路由表本地缓存**：持久化最近活跃的最多 120 个 DHT 节点，热启动跳过慢速冷 Bootstrap。
  - Bootstrap 节点：`router.bittorrent.com:6881`、`router.utorrent.com:6881`、`dht.transmissionbt.com:6881`、`dht.aelitis.com:6881`（本地随机高位 UDP 端口绑定，不绑死 6881）。
- **`UdpTrackerClient.java`**：
  - 完整实现 BEP 15（`connect` 获取 `connection_id` → `announce` 获取 compact peers / 公告 `port = publicPort`）。
  - 内置 10+ 个免费公共 UDP Tracker（混用 `1337`、`6969`、`80`、`443` 等端口），每次随机挑 3~5 个并发竞速。
  - **严格遵守 Tracker 礼仪**：记录每个 Tracker 返回的 `interval` 与最小 60 秒客户端冷却，绝不高频刷爆公共 Tracker。
- **`BtDiscoveryProvider.java`**：
  - 组合 `MainlineDhtClient` + `UdpTrackerClient` 并行加速。
  - **FRP 保护机制**：当服务器显式配置了 `publicHost` 且判定与本机直连出口不一致（如 FRP 公共域名/异地 IP）时，**默认自动跳过从本机发送 BT announce**（防止往 DHT 写入错误本机出口 IP），并在日志与 UI 清晰提示；公网直连、路由器端口映射或 VPS 独立 `announceOnly` 模式下正常启用。

#### 3.4 本地持久化缓存：`DiscoveryCache.java`
- 统一存放在游戏配置/数据目录（Android/PC 通用，通过 `FileUtils` / `Gdx.files` 或 `HeadlessRoom` 的 `config` 目录）：
  1. `mp_known_servers.json`：最近验证成功过的服务器列表（最多 64 条，带上次房名、模式、最后活跃时间）；
  2. `mp_dht_nodes.json`：最近活跃的 DHT Good Nodes（最多 120 条）；
  3. `mp_nostr_identity.dat`：本机自动生成的 32 字节 Nostr 私钥（用于稳定房主身份与签名）；
  4. `mp_blocked_servers.json`：用户本地拉黑的 IP / `hostPubkey`。

---

### 模块 4：`RoomServer`、`HeadlessRoom`、`RoomClient` 与 UI 集成

#### 4.1 服务端集成（[RoomServer.java](file:///mnt/datas/workspace/spd-maker/mod-multiplayer/src/main/java/dev/spdmaker/mp/server/RoomServer.java) & [HeadlessRoom.java](file:///mnt/datas/workspace/spd-maker/mod-multiplayer/src/main/java/dev/spdmaker/mp/server/HeadlessRoom.java)）
- **`RoomServer.java`**：
  - 在 `NettyTransport.Listener.received` / 握手前置阶段识别 `Wire.StatusQuery`：直接拼装当前房间快照元数据回复 `Wire.StatusReply` 并立即 `peer.close()`，**绝不分配 `Player` 或触发游戏逻辑**。
  - 新增 `RoomServer.listen(...)` 重载或 `attachP2pEndpoint(NettyTransport.Endpoint)`：允许一个 `RoomServer` 同时接管 TCP/WS 端点与 `UdpKcpTransport` P2P 端点（共享同一个 `RoomServer` `Listener` 回调，同一房间既能局域网/FRP 直连，也能 P2P 打洞进房！）。
  - 接入 `ServerPublisher`（驱动 Nostr 120s 续约 + 房间人数/阶段变更时节流更新 + 可选 BT DHT/Tracker 15 分钟续约；`room.close()` 时立即停止并发送下线覆盖事件）。
- **`HeadlessRoom.java`**：
  - 完整保留现有系统属性，新增可选公开配置属性：
    - `spd.server.public`（`true`/`false`，默认 `false`）
    - `spd.server.name`（房间名）
    - `spd.server.publicHost`（公网 IP 或 FRP 域名，可选）
    - `spd.server.publicPort`（公网映射端口，默认同 `spd.server.port`）
    - `spd.server.p2p`（`true`/`false`，可选开启 UDP/KCP 打洞）
    - `spd.server.btAnnounce`（`true`/`false`，无异地 `publicHost` 时默认随 `public` 开启）
    - `spd.server.nostrRelays` / `spd.server.btTrackers` / `spd.server.stunServers` / `spd.server.udpRelay`（逗号分隔覆盖默认值）
    - `spd.server.announceOnly`（`true` 时不启动 libGDX 游戏循环，作为超轻量独立 BT DHT/Tracker Announcer 运行，专门供自建 FRP VPS 上代发公网 IP 心跳！）。

#### 4.2 客户端连接集成（[RoomClient.java](file:///mnt/datas/workspace/spd-maker/mod-multiplayer/src/main/java/dev/spdmaker/mp/client/RoomClient.java)）
- 支持接入 `p2p://<hostPubkeyHex>` 目标：
  - 连接阶段在独立 I/O 线程执行：`收集候选地址 → 通过 Nostr kind 25078 发打洞请求 → 收到房主回包并发打洞 → 锁定通道切换 UdpKcpTransport`；
  - 将细粒度状态通过 `status` 暴露给 UI（`Gathering network…` / `Signaling host…` / `Punching NAT…` / `Connected via IPv6` / `Connected via P2P` / `NAT traversal failed (strict NAT)`）；
  - 建连成功后返回标准 `NettyTransport.Peer`，后续游戏协议、重连、同步与现有 TCP/WS 路径 100% 一致。

#### 4.3 UI 与本地化（[RoomScene.java](file:///mnt/datas/workspace/spd-maker/mod-multiplayer/src/main/java/dev/spdmaker/mp/client/RoomScene.java)、[RoomUi.java](file:///mnt/datas/workspace/spd-maker/mod-multiplayer/src/main/java/dev/spdmaker/mp/client/RoomUi.java)、[RoomPrefs.java](file:///mnt/datas/workspace/spd-maker/mod-multiplayer/src/main/java/dev/spdmaker/mp/client/RoomPrefs.java)、`room.properties`、`room_zh_CN.properties`）
1. **内置「公共服务器列表」界面（支持横竖屏自适应）**：
   - 在 `RoomScene` 的加入房间区域增加「服务器列表」按钮（或独立浏览弹窗/标签页，不挤压现有直连输入框与邀请码流程）。
   - **渐进式 UI 加载**：
     - 进入列表立即展示缓存中的在线服并显示顶部轻提示（如「正在发现服务器… 缓存/Nostr/Tracker/DHT」）；
     - IO 线程通过 `ConcurrentLinkedQueue` 将新发现/探活完成条目推送到渲染线程增量刷新（按 `已验证低延迟 → P2P 可达 → 探活中` 排序）；
     - 列表条目清晰展示：房名、人数（`1/4`）、模式（同层/分层）、连接标签（`直连` / `FRP` / `IPv6` / `P2P`）、延迟（`42ms`）、Mod 数、版本兼容性提示；
     - 支持：点击直接加入、手动刷新（带冷却防滥用）、长按/次级按钮本地屏蔽该服务器、以及轻量「网络设置（自定义 Relay/Tracker/STUN/中继）」入口。
   - **按需生命周期**：打开服务器列表时启动发现器，离开列表/进入游戏/退出 `RoomScene` 时立刻 `stopDiscovery()` 关闭全部发现连接与 UDP Socket（Android 零后台耗电）。
2. **建房界面增强（零门槛 + 进阶公网/FRP）**：
   - 在创建房间卡片中支持：
     - 可选开关「公开到服务器列表」+ 房间名编辑（持久化到 `RoomPrefs`）；
     - 默认公开建房即启用 **零门槛 P2P 模式（IPv6 + UPnP + STUN UDP 打洞 + Nostr 上榜）**；
     - 在大厅顶部状态区展示当前公网可达状态（例如 `公开 · IPv6/P2P 就绪`、`公开 · FRP`、`公开 · 严格 NAT（可能受限）`）；
     - 提供「高级网络配置」弹窗：本地端口、公网端口、公网 IP / FRP 域名、BT DHT/Tracker 开关、可选 UDP 中继地址，并写明清晰的中文/英文提示（例如填了异地 FRP 地址时自动通过 Nostr 上榜）。
   - **中英文双语完整补齐**：同时更新 `room.properties` 与 `room_zh_CN.properties`，禁止硬编码未本地化文案。

#### 4.4 Android 端注意事项（[AndroidManifest.xml](file:///mnt/datas/workspace/spd-maker/launcher-android/src/main/AndroidManifest.xml)）
- 确认合并后 Android 具备 `INTERNET` 与 `ACCESS_NETWORK_STATE` 权限（若上游未包含则补充），不引入高危敏感权限；
- 手机端公开建房时，在大厅界面给出温和提示：保持游戏在前台以防系统休眠中断 UDP 映射。

---

## 四、推荐分步实施顺序

建议按以下 6 个里程碑顺序稳步推进，每完成一步即跑一次对应模块单元测试：

1. **Milestone 1：协议与安全基础设施**
   - `Wire` 新增 `STATUS_QUERY`/`STATUS_REPLY`、`RoomAddress` 支持 IPv6 与 `p2p://`；
   - `mp-transport` 实现 `AddressGuard`、`NettyTransport.probe` 与连接槽位解耦；
   - `RoomServer` 支持无状态 `STATUS_QUERY` 回复 + 单测验证。
2. **Milestone 2：纯 Java 加密/编解码与双轨发现协议内核**
   - 实现 `MiniJson`、`Secp256k1Schnorr`（含 BIP-340 官方向量测试）、`NostrClient`、`NostrDiscoveryProvider`；
   - 实现 `Bencode`、`MainlineDhtClient`（BEP 5 + BEP 43 `ro:1` + Good Nodes 缓存）、`UdpTrackerClient`（BEP 15）、`BtDiscoveryProvider`；
   - 实现 `DiscoveryCache` 与 `DiscoveryManager`（渐进回调 + 去重 + 限流 TCP 探活）。
3. **Milestone 3：纯 Java KCP 与 NAT 打洞引擎**
   - 实现 `KcpCore`、`UdpKcpTransport`（实现 `NettyTransport.Peer`/`Listener`/`Endpoint`）；
   - 实现 `StunClient`、`UpnpMapper`、`CandidateGatherer`、`UdpHolePuncher`（含 `SPDP` 握手与并发防洪）及 `UdpRelayClient` 预留接口；
   - 补齐本地 loopback KCP 丢包乱序单测 + 双端打洞接入真实 `RoomServer`/`RoomClient` 端到端本地单测。
4. **Milestone 4：服务端双模接入与 `HeadlessRoom` 增强**
   - `RoomServer` 接入 `ServerPublisher` 与 P2P `UdpKcpTransport` 挂载；
   - `HeadlessRoom` 补齐所有公开/FRP/P2P/自定义 Relay 与 `announceOnly` 独立 BT 通告器参数。
5. **Milestone 5：客户端 `RoomClient` P2P 拨号 + 渐进式服务器列表 UI 与建房设置**
   - `RoomClient` 支持 `p2p://` 信令协调与打洞建连状态回显；
   - `RoomScene` / `RoomUi` / `RoomPrefs` 实现服务器列表、渐进加载、拉黑、零门槛公开建房与高级网络配置弹窗 + 中英文双语。
6. **Milestone 6：全量编译测试、Android D8 审计与 APK 打包**
   - 审查所有新增代码无 Java 9+ 不兼容 API、无外部未打包依赖；
   - 执行全量本地快速单测、PC 安装构建、以及 Android Debug APK 打包。

---

## 五、本地单元测试与验收清单

完成交付前必须全部通过以下验证（禁止运行模拟器/Docker）：

### 5.1 必须覆盖的本地单元测试
- [ ] `Secp256k1SchnorrTest`：BIP-340 官方测试向量全通过 + 篡改消息/公钥验签失败。
- [ ] `MiniJsonTest` & `BencodeTest`：正常往返 + 畸形数据/深度超限/长度超限安全拒绝。
- [ ] `AddressGuardTest`：回环/私网/链路本地/组播拦截、域名解析私网拦截、非法端口拦截、单 IP 端口配额与并发上限验证。
- [ ] `StunCodecTest` / `UdpTrackerCodecTest` / `MainlineDhtCodecTest`：RFC 5389（IPv4/IPv6 XOR-MAPPED-ADDRESS）、BEP 15、BEP 5/43（验证发出报文必含 `ro=1` 且支持 `implied_port=0`）。
- [ ] `StatusProbeTest`：`RoomServer` 正常响应 `StatusQuery` 后立即断连，不占用玩家席位且不影响正常玩家加入。
- [ ] `KcpCoreTest` & `UdpKcpTransportLoopbackTest`：模拟丢包/乱序与大帧（含接近 `Wire.MAX_FRAME`）可靠传输。
- [ ] `UdpHolePuncherLoopbackTest`：双端通过内存信令交换候选地址完成打洞并切换到 KCP，直接跑通 `RoomServer` ↔ `RoomClient` 完整握手与大厅通信。
- [ ] `DiscoveryManagerTest`：本地缓存秒出 + Mock Nostr Relay + Mock DHT/Tracker 渐进式去重、离线剔除、黑名单过滤与探活限流。
- [ ] `RoomAddressTest`：IPv6 URI、`p2p://` URI 以及既有 `SPD1-` 邀请码和 IPv4/域名全部通过。

### 5.2 必须执行的构建与打包命令
```bash
./gradlew :mp-protocol:test :mp-transport:test :mod-multiplayer:test
./gradlew :loader-pc:installDist
./gradlew :loader-android-aot:assembleKernel
```
交付物确认：
- 所有上述测试与构建均退出码 `0`；
- 生成可实测 APK：`build/phase2/spd-kernel-debug.apk`；
- 最终汇报中明确列出修改/新增文件清单、已运行测试结果、APK 路径，以及任何已知限制或待实测验证点，便于后续人工与验收审查。
