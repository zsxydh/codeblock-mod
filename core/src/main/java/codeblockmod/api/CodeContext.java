/*
 * Copyright (C) 2026 zsxydh
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package codeblockmod.api;

/**
 * 代码方块运行时的上下文。cin/cout 最终映射到红石信号：
 * 红石强度 0-15 即十六进制 0-F，十进制值就是强度整数本身。
 * channel 约定为 Direction 的 id：0=下 1=上 2=北 3=南 4=西 5=东。
 */
public interface CodeContext {
    /** 读取某通道（方块某个面）接收到的红石强度，返回 0-15。 */
    int readInput(int channel);

    /** 向某通道（方块某个面）输出红石强度，自动 clamp 到 0-15。 */
    void writeOutput(int channel, int value);

    /**
     * 读取一个跨 tick 持久化的整数状态（计时器、计数器、标志位等都靠它）。
     * 每个代码方块有自己独立的状态表，key 不存在时返回 0。
     */
    int getStateInt(String key);

    /** 写入一个跨 tick 持久化的整数状态。 */
    void setState(String key, int value);

    /**
     * 协作式等待：让方块在接下来 n 个游戏 tick 内"什么都不做"（不调用 onTick），
     * 既不阻塞游戏线程也不会卡服。用于实现延时 / 计时器。1 tick ≈ 50ms（20 tick/秒）。
     */
    void sleepTicks(long n);

    /**
     * 阻塞式等待指定毫秒（真阻塞，而非协作式跳过）。用于在 while 永久循环里让出 CPU、降低频率，
     * 并能在被看门狗/重载中断时立即退出循环。1 秒 = 1000 毫秒。
     */
    void sleep(long millis);

    // ===== 控制台 / 聊天框输出 =====

    /**
     * 在聊天框发送一条文字消息（方圆 64 格内的所有玩家可见）。
     * @param text 消息文本（支持 Minecraft 颜色代码如 §c红色 §6金色 §b青色 等）
     */
    void sendMessage(String text);

    /**
     * 发送带点击事件的聊天消息（鼠标悬停下划线 + 点击打开链接/执行命令）。
     * @param text 显示文本
     * @param url  点击后打开的 URL 或命令（以 "http" 开头为链接，否则视为 MC 命令）
     */
    void sendClickable(String text, String url);

    /**
     * 播放音效（方圆 16 格内所有玩家可听到）。
     * @param soundId 音效 ID，例如 "block.note_block.harp"、"entity.experience_orb.pickup"、
     *                "block.anvil.use"、"entity.player.levelup"、"ui.button.click"
     */
    void playSound(String soundId);

    /**
     * 在玩家热力栏上方显示短暂文字（Action Bar），约 3 秒消失。
     * 支持颜色代码。
     */
    void sendActionBar(String text);

    /**
     * 在屏幕中央显示大标题文字（全屏可见），支持颜色代码。
     */
    void sendTitle(String text);

    // ===== 扩展 I/O =====

    /** 读取所有6个面的红石强度，返回最大值。 */
    int readInputMax();

    /** 向所有6个面同时输出相同强度（自动 clamp 到 0-15）。 */
    void writeOutputAll(int value);

    /** 调试：返回 6 个方向当前红石输入强度的可读字符串，用于确认拉杆/压力板到底接在哪一面。 */
    String debugInputs();

    /**
     * 检测某通道输入是否发生变化（与上次调用此方法时的值不同）。
     * <p>
     * 用法：在 while 循环中每轮调用，只在按钮按下/松开等"边沿"时返回 true，
     * 避免按钮信号持续高电平被反复识别为多次按下（按钮抖动问题）。
     * <p>
     * 示例：
     * <pre>{@code
     * if (ctx.inputChanged(4)) {        // 西面信号变了
     *     if (ctx.readInput(4) > 0) {   // 且现在变高了 = 按下
     *         // 只在这里执行"按下一次"的逻辑
     *     }
     * }
     * }</pre>
     */
    boolean inputChanged(int channel);

    /**
     * 通用值变化检测：当指定 key 对应的当前值与上次调用时不同才返回 true。
     * 比 inputChanged(int) 更灵活——可以监控任意整数（不一定是红石通道），
     * 比如变量、计算结果、多个信号的组合等。特别适合按钮去抖、状态迁移检测场景：
     * 同一个键按得再快、信号持续多久，都只在"变化那一瞬间"返回 true 一次。
     * 示例：
     *   int westBtn = ctx.readInput(4);
     *   if (ctx.valueChanged("westBtn", westBtn)) {
     *       if (westBtn > 0) { count = count + 1; }  // 上升沿：按下才+1
     *   }
     * @param key   监控项的名字（每个独立监控对象用不同key，支持中文）
     * @param value 当前值
     * @return 当前值与上次记录的不同时返回 true；首次调用也返回 true
     */
    boolean valueChanged(String key, int value);

    // ===== 音频（自定义文件）=====

    /**
     * 从存档目录的 res/media/ 下播放音频文件（mp3/wav/ogg）。
     * @param filename 文件名（不含路径前缀，如 "ding.mp3"）
     * @param volume   音量 0.0~1.0
     */
    void playAudio(String filename, float volume);

    /**
     * 停止该代码方块当前正在播放的所有自定义音频（playAudio 触发的）。
     */
    void stopAudio();

    /**
     * 停止该代码方块当前正在播放的指定自定义音频文件。
     * @param filename 文件名（不含路径前缀，如 "ding.mp3"），须与 playAudio 传入的文件名一致
     */
    void stopAudio(String filename);

    /**
     * 执行一条 Minecraft 命令（【最高权限】ALL_PERMISSIONS，位置=方块中心）。
     * 命令文本可省略前导 "/"。此方法经主线程执行，不阻塞用户脚本线程。
     * 即使执行者不是 OP、服务器关闭了命令，也能执行成功。
     * 示例："say Hello"、"give @a diamond 1"、"setblock ~ ~ ~ stone"
     * @param command 命令文本
     */
    void executeCommand(String command);

    /**
     * 以某个玩家的身份执行命令（权限同样强制拉满为 ALL_PERMISSIONS）。
     * 好处：命令里的 {@code @s} 会指向这个玩家（例如 "give @s diamond 1" 直接进他背包），
     * 且不需要他是 OP。
     * @param playerName 玩家名（在线玩家，可忽略大小写）
     * @param command    命令文本
     */
    void executeCommandAs(String playerName, String command);

    // ===== 字符串状态（跨 tick 持久化）=====

    /** 写入一个跨 tick 持久化的字符串状态（key 不存在时读取返回 ""）。 */
    void setString(String key, String value);

    /** 读取一个跨 tick 持久化的字符串状态，不存在返回 ""。 */
    String getString(String key);

    // ===== 字符串数组（一维）：通用的字符串数组，可当名单/记分表/排队序列等使用 =====

    /** 向数组末尾追加一个字符串（允许重复）。 */
    void arrayAdd(String key, String value);

    /** 追加一个字符串，仅当数组里还没有它时才加（去重）。 */
    void arrayAddOnce(String key, String value);

    /** 从数组里移除第一个匹配的字符串。 */
    void arrayRemove(String key, String value);

    /** 清空整个数组。 */
    void arrayClear(String key);

    /** 数组长度（元素个数）。 */
    int arraySize(String key);

    /** 取数组第 index 个元素（0 起），越界返回 ""。 */
    String arrayGet(String key, int index);

    /** 查找字符串在数组里的位置（0 起），不存在返回 -1。 */
    int arrayFind(String key, String value);

    /** 把数组用分隔符拼成一个字符串（如用 "、" 连接成 "张三、李四"）。 */
    String arrayJoin(String key, String separator);

    // ===== 字符串二维数组：行 × 列的表格 =====

    /** 清空整个二维数组。 */
    void array2DClear(String key);

    /** 设定二维数组的列数（初始化时调用）。 */
    void array2DSetCols(String key, int cols);

    /** 写入二维数组第 row 行第 col 列（都从 0 起）。行/列不够会自动补空串。 */
    void array2DSet(String key, int row, int col, String value);

    /** 取二维数组第 row 行第 col 列，越界返回 ""。 */
    String array2DGet(String key, int row, int col);

    /** 二维数组有多少行。 */
    int array2DRows(String key);

    /** 二维数组有多少列。 */
    int array2DCols(String key);

    /** 在整张二维表里查找字符串，返回所在行号（0 起），找不到返回 -1。 */
    int array2DFind(String key, String value);

    /** 把二维数组第 row 行用分隔符拼成一个字符串。 */
    String array2DRowJoin(String key, int row, String separator);

    // ===== 旧版兼容别名：listXxx 等同 arrayXxx（早期版本叫"名单"，保留以免老程序编译失败）=====

    /** @deprecated 用 {@link #arrayAdd(String, String)}。 */
    @Deprecated default void listAdd(String key, String value) { arrayAdd(key, value); }
    /** @deprecated 用 {@link #arrayAddOnce(String, String)}。 */
    @Deprecated default void listAddOnce(String key, String value) { arrayAddOnce(key, value); }
    /** @deprecated 用 {@link #arrayRemove(String, String)}。 */
    @Deprecated default void listRemove(String key, String value) { arrayRemove(key, value); }
    /** @deprecated 用 {@link #arrayClear(String)}。 */
    @Deprecated default void listClear(String key) { arrayClear(key); }
    /** @deprecated 用 {@link #arraySize(String)}。 */
    @Deprecated default int listSize(String key) { return arraySize(key); }
    /** @deprecated 用 {@link #arrayGet(String, int)}。 */
    @Deprecated default String listGet(String key, int index) { return arrayGet(key, index); }
    /** @deprecated 用 {@link #arrayFind(String, String)}。 */
    @Deprecated default int listFind(String key, String value) { return arrayFind(key, value); }
    /** @deprecated 用 {@link #arrayJoin(String, String)}。 */
    @Deprecated default String listJoin(String key, String separator) { return arrayJoin(key, separator); }

    // ===== 玩家查询：识别"是谁按了按钮" =====

    /** 返回距离代码方块最近的玩家名（默认 64 格内），没有则返回 ""。 */
    String nearestPlayer();

    /** 返回距离代码方块最近的玩家名（指定半径，格），没有则返回 ""。 */
    String nearestPlayer(double radius);

    /** 代码方块 64 格内的玩家数量。 */
    int playerCount();

    // ===== 精确识别"是谁按了按钮"（监听玩家右键交互，比 nearestPlayer 准）=====

    /**
     * 谁最后按过【相对本方块 (dx,dy,dz) 处】的方块？例：按钮装在西面一格 → whoUsed(-1,0,0)。
     * <p>
     * 这是监听玩家右键交互得到的，不靠"谁离得近"猜——多人围在一起时，
     * 只有真正伸手按下去的那个人会被记到。
     * 默认只认 20 刻（1 秒）内的交互，避免很久以前的操作被误判。
     * @return 玩家名；没人按过或已超时返回 ""
     */
    String whoUsed(int dx, int dy, int dz);

    /**
     * 同 {@link #whoUsed(int, int, int)}，可自定义时间窗口。
     * @param withinTicks 只认这么多 tick 内的交互（20 刻 = 1 秒）；传 0 或负数 = 不限时间
     */
    String whoUsed(int dx, int dy, int dz, int withinTicks);

    /**
     * 半径 radius 格内（含方块自身周围），谁【最近】交互过方块？
     * 适合按钮装得比较随意、不想算相对坐标的场景；按钮不止一个时用这个最省事。
     * @return 玩家名；没有返回 ""
     */
    String whoUsedNearby(double radius);

    /**
     * 同 {@link #whoUsedNearby(double)}，可自定义时间窗口。
     * @param withinTicks 只认这么多 tick 内的交互；0 或负数 = 不限时间
     */
    String whoUsedNearby(double radius, int withinTicks);

    // ===== 带返回值的命令：execute 条件判断 / store result =====

    /**
     * 执行命令并【拿到结果值】——这是给 /execute 这类条件命令用的。
     * <ul>
     *   <li>{@code 0} = 条件不成立 / 命令失败（如 execute if 判定为假）</li>
     *   <li>{@code 1} = 命令执行成功</li>
     *   <li>其他数值 = 命令本身返回的值（如 {@code execute store result}、
     *       {@code data get}、{@code scoreboard players get} 这类带数值结果的命令）</li>
     * </ul>
     * 示例：
     * <pre>{@code
     * int r = ctx.executeCommandResult("execute if block ~ ~1 ~ minecraft:stone run say hi");
     * if (r > 0) { ctx.writeOutput(5, 15); }   // 判定成立 → 输出红石信号
     * }</pre>
     * @param command 命令文本（可省略前导 "/"）
     * @return 命令结果值，失败为 0
     */
    int executeCommandResult(String command);

    /**
     * 只判断命令是否成立（等价于 {@code executeCommandResult(cmd) > 0}），
     * 专供 /execute 条件语句使用，写 if 更顺手。
     * @param command 命令文本
     * @return 条件成立（命令成功）返回 true，否则 false
     */
    boolean executeCommandTest(String command);

    /**
     * 以某玩家身份执行命令并拿结果值（权限最高，@s 指向他）。
     * @param playerName 玩家名
     * @param command    命令文本
     * @return 命令结果值，失败为 0
     */
    int executeCommandResultAs(String playerName, String command);

    // ===== 记分板读写（配合 execute store result score 闭环用）=====

    /**
     * 读取某玩家在记分板目标（objective）上的分数。
     * 目标不存在 / 玩家还没有这条分数时返回 0。
     * 等价命令：{@code scoreboard players get <player> <objective>}（其返回值就是分数本身）。
     * @param objective 记分板目标名（如 "money"、"kills"）
     * @param player    玩家名（在线或离线均可，离线玩家也能读历史分）
     * @return 分数；查不到返回 0
     */
    int getScore(String objective, String player);

    /**
     * 设置某玩家在记分板目标上的分数。目标不存在时会自动创建一个 dummy 类型目标。
     * 等价命令：{@code scoreboard players set <player> <objective> <value>}。
     * @param objective 记分板目标名
     * @param player    玩家名
     * @param value     要设成的分数
     */
    void setScore(String objective, String player, int value);

    /**
     * 给某玩家在记分板目标上的分数增减（传负数即减法）。
     * 等价命令：{@code scoreboard players add <player> <objective> <delta>}。
     * @param objective 记分板目标名
     * @param player    玩家名
     * @param delta     增量（负数即减）
     */
    void addScore(String objective, String player, int delta);

    // ===== 多方块通信总线：代码方块之间极速直传，不经红石、不随 tick、毫秒级到达 =====

    /**
     * 向指定总线频道发送一个整数。世界中任意代码方块只要用相同频道名调用 busReceive，
     * 即可在毫秒内拿到这个值——相当于在两块之间架了一座"高速桥梁"，完全不碰红石线、不受游戏 tick 影响。
     * 频道名随意起（如 "能量"、"linkA"），发送方和接收方约定一致即可；一个频道可被多块同时收（广播）。
     * @param channel 总线频道名（区分大小写，支持中文）
     * @param value   要发送的整数
     */
    void busSend(String channel, int value);

    /**
     * 读取指定总线频道上最近一次收到的整数。没有任何方块发过则返回 0。
     * @param channel 总线频道名（须与发送方一致）
     */
    int busReceive(String channel);

    /**
     * 向指定总线频道发送一段文本（玩家名、消息等都可）。
     * @param channel 总线频道名
     * @param value   要发送的字符串
     */
    void busSendString(String channel, String value);

    /**
     * 读取指定总线频道上最近一次收到的文本。没有收到过返回 ""。
     * @param channel 总线频道名
     */
    String busReceiveString(String channel);

    // ===== 第二窗口特效控制（客户端渲染，供 Blockly 积木 set_lip_color / render_second_window 用）=====

    /**
     * 设置第二原生窗口的唇色叠加层（文档阶段3）。
     * 由 Blockly 积木 set_lip_color 触发；参数取 0~255 的整型 RGBA，a=0 表示关闭叠加。
     * 客户端侧委托到 SecondWindowRenderer；多人服/纯服务端执行时为 no-op。
     */
    void setLipColor(int r, int g, int b, int a);

    /** 清除第二窗口的唇色叠加层（恢复纯纹理/背景渲染）。 */
    void clearLipColor();

    /**
     * 请求第二原生窗口立即重绘（文档：供 Blockly 积木 render_second_window 触发）。
     * 客户端侧置位 redrawRequested；多人服/纯服务端执行时为 no-op。
     */
    void renderSecondWindow();

    /**
     * 切换第二窗口显示源（文档阶段2：把游戏内元素抠出来显示）。
     * @param source "blocks"=方块贴图集, "ui"=背包UI元素, "screenshot"=主画面（占位）。
     *               下一帧自动重建纹理；多人服/纯服务端执行时为 no-op。
     */
    void setSecondWindowSource(String source);

    // ===== 可配置第二窗口（区别于内置固定 400x300 单例，支持多窗口 + 自定义大小/位置/全屏/可关闭）=====

    /**
     * 创建一个【可配置】的第二原生窗口。
     * 与内置第二窗口（固定 400x300 单例）独立，可创建多个、可设大小/位置/是否可关闭/是否可全屏。
     * 仅客户端执行有效；多人服/纯服务端执行时为 no-op。
     * @param id            唯一标识（字母/数字/_/中文，非空；重复 id 返回 ""）
     * @param width/height  初始像素尺寸（>=32）
     * @param x/y           屏幕左上角坐标
     * @param closable      是否允许用户点 × 关闭
     * @param fullscreenCap 是否允许切全屏（Alt+Enter 或调 toggleSecondWindowFullscreen）
     * @param resizable     是否允许拖拽改变尺寸（语义标志）
     * @param focusable     是否抢焦点（true=前台创建，MC 失去焦点自动暂停；false=后台创建，MC 不掉焦点）
     * @return 成功返回 id；id 已存在 / 参数非法 / 非客户端返回 ""
     */
    String createSecondWindow(String id, int width, int height, int x, int y,
                              boolean closable, boolean fullscreenCap, boolean resizable,
                              boolean focusable);

    /** 改变可配置第二窗口尺寸（立即生效）。id 不存在则 no-op。 */
    void resizeSecondWindow(String id, int width, int height);

    /** 切换可配置第二窗口全屏 / 窗口化（仅创建时 fullscreenCap=true 才生效）。 */
    void toggleSecondWindowFullscreen(String id);

    /** 设置可配置第二窗口背景色（RGBA 0~1 浮点；a=0 全透明）。 */
    void setSecondWindowColor(String id, float r, float g, float b, float a);

    /** 设置可配置第二窗口内显示的文字。支持 Minecraft § 颜色码（§c红 §a绿 §b青 §7灰 §l粗体 §r重置 等），换行用 \n。 */
    void setSecondWindowText(String id, String text);

    /** 完整设置文字：text + 大小(像素高) + 九宫格位置(0=左/上 1=中 2=右/下) + 基础色(0xAARRGGBB，§码仍可覆盖) + 数字坐标位置(posX/posY, -1=跟随九宫格)。 */
    void setSecondWindowTextEx(String id, String text, int fontSize, int anchorX, int anchorY, int baseColor, int posX, int posY);

    /** 只改文字位置（px/py 像素坐标，-1 表示跟随九宫格 anchor）。 */
    void setSecondWindowTextPos(String id, int posX, int posY);

    /** 修改可配置第二窗口的标题栏文字（§码会被去掉，纯文本显示）。 */
    void setSecondWindowTitle(String id, String title);

    /** 主动关闭并销毁可配置第二窗口（与 × 按钮等效，总是允许）。 */
    void closeSecondWindow(String id);

    /** 查询某可配置第二窗口是否还活着。 */
    boolean hasSecondWindow(String id);

    /**
     * 清屏：清掉可配置第二窗口内显示的所有内容（文字 + 画面镜像），恢复纯背景色。
     * 窗口本身不关闭（区别于 closeSecondWindow）。id 不存在则 no-op。
     */
    void clearSecondWindow(String id);

    /**
     * 移动可配置第二窗口到屏幕坐标 (x,y)。
     * 比关闭+重建轻量得多（不重建 GL 上下文/纹理/shader），适合反复改位置的动效。
     * 跨线程安全：主线程代做 glfwSetWindowPos。id 不存在则 no-op。
     */
    void moveSecondWindow(String id, int x, int y);

    /**
     * 按增量移动可配置第二窗口：当前位置 + (dx,dy)。
     * 逐次调用即累加位移——放进循环/每 tick 调用，配合变量递增即可做持续移动或加速轨迹。
     * 跨线程安全：主线程代做 glfwSetWindowPos。id 不存在则 no-op。
     */
    void moveSecondWindowBy(String id, int dx, int dy);

    /**
     * 按百分比缩放可配置第二窗口：100=原尺寸，110=放大 10%，90=缩小 10%。
     * 逐次调用即相对当前尺寸连续缩放；结果钳制在 32~4096 像素。
     * 跨线程安全：主线程代做 glfwSetWindowSize。id 不存在则 no-op。
     */
    void scaleSecondWindow(String id, int percent);

    /**
     * 主窗口黑屏开关（渲染重定向阶段 A）。
     * @param suppress true=主窗口黑屏（跳过 GameRenderer.render 主体，游戏逻辑继续运行）；
     *                 false=正常渲染（原版行为）
     * 用途：配合「复刻主画面」积木，主窗口黑屏后用小窗口显示画面。
     */
    void setSuppressMainRender(boolean suppress);

    /** 查询主窗口是否处于黑屏模式。 */
    boolean isSuppressMainRender();

    /**
     * 小窗口黑屏开关（与主窗口黑屏独立，可单独黑屏某个小窗口）。
     * @param id       窗口编号（仅对小窗口有效）
     * @param suppress true=黑屏（跳过内容渲染，只清背景色）；false=正常渲染
     */
    void setSuppressWindow(String id, boolean suppress);

    /** 查询某小窗口是否处于黑屏模式。 */
    boolean isWindowSuppressed(String id);

    /** V3.34：设置框选区域显示源：从主画面裁剪 (x,y,w,h) 区域实时复制到窗口。
     *  坐标为屏幕像素（左上原点，与 GUI 一致）；绘制时 UV 裁剪，改区域零额外抓帧成本，可循环动态改。
     *  frameInterval=每多少帧抓一次（1=每帧最流畅，10=默认）。 */
    void setWindowRegion(String id, int x, int y, int w, int h, int frameInterval);

    /** V3.34：设置区域显示效果：rotation 0/1/2/3=0°/90°/180°/270°顺时针；mirror 0=无 1=左右 2=上下。 */
    void setWindowRegionEffect(String id, int rotation, int mirror);

    /** V3.35：设置区域显示效果（任意角度）：degrees 顺时针度数（任意浮点值，自动归一到 0-360）；mirror 同上。
     *  顶点旋转实现，0/90/180/270 与步进版语义一致；旋转后越界部分自动等比缩小适配窗口。 */
    void setWindowRegionEffectDeg(String id, float degrees, int mirror);

    /** V3.34：设置任意界面显示源：界面类简单名匹配（忽略大小写，Screen 后缀可省略），
     *  打开匹配界面时小窗实时复刻（等比黑底居中），关闭后定格最后一帧。 */
    void setWindowCustomScreen(String id, String screenName, int frameInterval);

    /** V3.35：设置四角扭曲：CSV "x1,y1,x2,y2,x3,y3,x4,y4"（顺时针 左上/右上/右下/左下，屏幕像素坐标）。
     *  与框选工具栏「扭曲」效果一致；空串清除扭曲恢复矩形。 */
    void setWindowRegionWarp(String id, String warpCsv);

    /** V3.36：设置任务栏分组：同组窗口在任务栏堆叠为一个独立应用图标（与 MC 主窗口分开）。
     *  group 相同的窗口自动堆叠同组；空串=恢复默认（回到与 MC 主窗口同组）。
     *  iconPath 空=按组名自动生成彩色图标；非空=png/jpg 图片文件路径。 */
    void setWindowTaskbarGroup(String id, String group, String iconPath);

    /**
     * 获取当前 F3 调试文本（左列+右列合并，\n 分隔）。F3 未开返回空字符串。
     * 用于在独立小窗口显示 F3 文字（配合 setSecondWindowText）。
     */
    String getF3Text();

    /** 查询 F3 是否已显示（有内容）。 */
    boolean hasF3Content();

    /** V3.40：设置套索：CSV "x1,y1,x2,y2,..."（屏幕像素坐标，≥3 点闭合多边形）。
     *  圈内显示实时画面、圈外=窗口背景色（配合 setBackgroundColor 实现透明感）；与扭曲互斥；空串清除。 */
    void setWindowRegionLasso(String id, String lassoCsv);

    /** V3.41：窗口显示图片：name 为存档 res/pictures/ 下相对路径（如 photo.png）或绝对路径。
     *  窗口尺寸自动跟随图片分辨率；找不到图片窗口置空并打日志。 */
    void setWindowPicture(String id, String pictureName);

    /** V3.41：窗口播放视频：name 为存档 res/videos/ 下相对路径（如 intro.mp4，mp4/H.264）或绝对路径。
     *  窗口尺寸自动跟随视频分辨率；loop=true 循环，false 播完定格末帧。音频暂不含。 */
    void setWindowVideo(String id, String videoName, boolean loop);

    /** 播放多窗口编排文件（.timeline.json）：file 为存档 res/program/ 下文件名或绝对路径。
     *  同一时间只允许一个编排在跑，重复调用会先停掉旧的。 */
    boolean playOrchestration(String file);

    /** 停止当前编排（关闭它创建的全部窗口与音频）。 */
    void stopOrchestration();

    /**
     * 主窗口 F3 抑制开关。
     * @param suppressed true=小窗口镜像 F3 时，主窗口不再绘制 F3 文字（F3 完整迁移到小窗口）；
     *                    false=恢复主窗口 F3 正常显示
     */
    void setF3MainSuppressed(boolean suppressed);

    /**
     * 设置可配置第二窗口的显示源（与单参版本不同：作用于脚本创建的可配置窗口，非内置单例）。
     * @param id     窗口编号
     * @param source ""=纯背景+文字（默认）；"screen"=实时镜像主窗口画面——
     *               任意界面都会被复刻到该窗口：背包/暂停/死亡/标题界面、以及任何模组的界面。
     *               机制：当前显示什么界面由 mc.gui.screen() 这一个变量决定，任何界面（含模组的）
     *               都画在主画面上，因此镜像主画面=复刻任意界面。每 10 帧刷新一次。
     */
    void setSecondWindowSource(String id, String source);

    /**
     * 设置可配置第二窗口的显示源 + 抓帧间隔（按 GPU/CPU 性能自调流畅度）。
     * @param id            窗口编号
     * @param source        ""=纯背景+文字；"screen"=实时镜像主画面（任意界面含模组GUI都会复刻）
     * @param frameInterval 每多少帧抓一次主画面：1=每帧最流畅最贵，10=默认，越大越省 CPU/GPU；<=0 用默认 10
     */
    void setSecondWindowSource(String id, String source, int frameInterval);

    /**
     * 开启/关闭「预设自动识别」：按主窗口当前界面（暂停DFU/背包ESC/死亡/主界面）自动切到
     * screenshot 实时抓屏并自动对齐窗口尺寸。作用于【内置单例第二窗口】，多人服/纯服务端执行时为 no-op。
     */
    void setSecondWindowPresetEnabled(boolean enabled);

    // ===== V3.44 Remote Transfer Block API =====

    /** Set this code block's remote transfer ID (for pairing with RemoteTransferBlock). */
    void setRemoteId(String id);

    /** Get this code block's remote transfer ID. */
    String getRemoteId();

    /** Set paired RemoteTransferBlock ID. Empty = unbind. */
    void setRemotePair(String pairedId);

    /** Get paired RemoteTransferBlock ID. */
    String getRemotePair();

    /** Set which face (0-5) this block sends remote signal to. -1 = auto. */
    void setRemoteFace(int face);

    /** Read remote redstone signal from paired RemoteTransferBlock. channel 0-5 = down/up/north/south/west/east. */
    int getRemoteSignal(int channel);

    /** Send redstone signal to paired RemoteTransferBlock via specified face. */
    void setRemoteSignal(int channel, int value);

    /** Unbind from paired RemoteTransferBlock. */
    void unbindRemote();
}
