
console.log("[CodeBlock Editor v2.6] init continue");
// ===== 键盘安全网 + IME 兜底 + 剪贴板 =====
(function() {
  // 检查目标是否是 Blockly 输入框
  function isBlocklyInput(el) {
    if (!el) return false;
    var tag = (el.tagName || '').toUpperCase();
    var cl = el.classList;
    return tag === 'INPUT' || tag === 'TEXTAREA' || el.isContentEditable ||
           !!(cl && (cl.contains('blocklyHtmlInput') || cl.contains('blocklyBubbleTextarea')));
  }

  // ---- Backspace/Delete 处理 ----
  document.addEventListener('keydown', function(e) {
    var isInput = isBlocklyInput(e.target);

    // 输入框内的 Backspace/Delete：确保不被阻止
    if (isInput && (e.key === 'Backspace' || e.key === 'Delete')) {
      return; // 不 preventDefault，让原生处理
    }

    // 非输入框的 Backspace：阻止浏览器后退
    if (e.key === 'Backspace') {
      e.preventDefault();
    }
  });

  // ---- IME 组合输入兜底 ----
  // MCEF 环境下 composition 事件可能不触发，用 keypress 作为备用路径
  var composing = false;
  var composeBuffer = "";

  document.addEventListener('compositionstart', function(e) {
    if (isBlocklyInput(e.target)) {
      composing = true;
      composeBuffer = "";
    }
  });

  document.addEventListener('compositionupdate', function(e) {
    if (composing && isBlocklyInput(e.target)) {
      composeBuffer = e.data || "";
    }
  });

  document.addEventListener('compositionend', function(e) {
    if (composing && isBlocklyInput(e.target)) {
      composing = false;
      // 如果 compositionend 没有自动插入文本，手动插入
      var data = e.data || composeBuffer;
      if (data && e.target.value.indexOf(data) === -1) {
        document.execCommand('insertText', false, data);
      }
      composeBuffer = "";
    }
  });

  // ---- 剪贴板：Ctrl+C / Ctrl+V / Ctrl+X 兜底 ----
  document.addEventListener('keydown', function(e) {
    if (!isBlocklyInput(e.target)) return;
    // Ctrl+V: 确保粘贴不被阻止
    if (e.ctrlKey || e.metaKey) {
      if (e.key === 'v' || e.key === 'V') {
        // 让浏览器原生处理粘贴
        return;
      }
      // Ctrl+C / Ctrl+X: 确保复制/剪切工作
      if (e.key === 'c' || e.key === 'C' || e.key === 'x' || e.key === 'X') {
        return; // 不阻止，让原生处理
      }
    }
  });

  // ---- Ctrl+A 全选兜底 ----
  document.addEventListener('keydown', function(e) {
    if ((e.ctrlKey || e.metaKey) && e.key === 'a' && isBlocklyInput(e.target)) {
      e.target.select();
      e.preventDefault();
    }
  });
})();

// ===== 通道下拉选项（0=下 1=上 2=北 3=南 4=西 5=东）=====
var CHANNELS = [
  ["下 (0)", "0"], ["上 (1)", "1"], ["北 (2)", "2"],
  ["南 (3)", "3"], ["西 (4)", "4"], ["东 (5)", "5"]
];

// ===== 右键 / 上下文菜单 完整中文化 =====
Blockly.Msg.UNDO = "撤销";
Blockly.Msg.REDO = "重做";
Blockly.Msg.DUPLICATE_BLOCK = "复制积木";
Blockly.Msg.DELETE_BLOCK = "删除积木";
Blockly.Msg.DELETE_X_BLOCKS = "删除 %1 个积木";
Blockly.Msg.CLEAN_UP = "整理积木";
Blockly.Msg.COLLAPSE_BLOCK = "折叠此积木";
Blockly.Msg.EXPAND_BLOCK = "展开此积木";
Blockly.Msg.COLLAPSE_ALL = "全部折叠";
Blockly.Msg.EXPAND_ALL = "全部展开";
Blockly.Msg.INLINE_INPUTS = "行内输入";
Blockly.Msg.EXTERNAL_INPUTS = "外部输入";
Blockly.Msg.DISABLE_BLOCK = "禁用积木";
Blockly.Msg.ENABLE_BLOCK = "启用积木";
Blockly.Msg.ADD_COMMENT = "添加注释";
Blockly.Msg.REMOVE_COMMENT = "删除注释";
Blockly.Msg.HELP = "帮助";
Blockly.Msg.CHANGE_VALUE_TITLE = "修改值：";
Blockly.Msg.DELETE_ALL_BLOCKS = "删除全部积木";

// ===== 命令积木公共下拉选项 =====
// 目标选择器
var CMD_TARGET = [
  ["自己", "@s"], ["所有玩家", "@a"], ["所有实体", "@e"],
  ["最近玩家", "@p"], ["随机玩家", "@r"]
];
// 常见物品
var CMD_ITEMS = [
  ["钻石", "minecraft:diamond"], ["钻石块", "minecraft:diamond_block"],
  ["铁锭", "minecraft:iron_ingot"], ["金锭", "minecraft:gold_ingot"],
  ["下界合金锭", "minecraft:netherite_ingot"], ["煤炭", "minecraft:coal"],
  ["红石粉", "minecraft:redstone"], ["青金石", "minecraft:lapis_lazuli"],
  ["绿宝石", "minecraft:emerald"], ["石英", "minecraft:quartz"],
  ["木棍", "minecraft:stick"], ["火把", "minecraft:torch"],
  ["弓", "minecraft:bow"], ["箭", "minecraft:arrow"],
  ["弩", "minecraft:crossbow"], ["三叉戟", "minecraft:trident"],
  ["盾牌", "minecraft:shield"], ["鞘翅", "minecraft:elytra"],
  ["烟花火箭", "minecraft:firework_rocket"], ["钓鱼竿", "minecraft:fishing_rod"],
  ["打火石", "minecraft:flint_and_steel"], ["水桶", "minecraft:water_bucket"],
  ["熔岩桶", "minecraft:lava_bucket"], ["牛奶桶", "minecraft:milk_bucket"],
  ["雪球", "minecraft:snowball"], ["末影珍珠", "minecraft:ender_pearl"],
  ["末影之眼", "minecraft:ender_eye"], ["经验瓶", "minecraft:experience_bottle"],
  ["附魔瓶", "minecraft:experience_bottle"],
  ["钻石剑", "minecraft:diamond_sword"], ["钻石镐", "minecraft:diamond_pickaxe"],
  ["钻石斧", "minecraft:diamond_axe"], ["钻石锹", "minecraft:diamond_shovel"],
  ["钻石锄", "minecraft:diamond_hoe"],
  ["钻石头盔", "minecraft:diamond_helmet"], ["钻石胸甲", "minecraft:diamond_chestplate"],
  ["钻石护腿", "minecraft:diamond_leggings"], ["钻石靴子", "minecraft:diamond_boots"],
  ["下界合金剑", "minecraft:netherite_sword"], ["下界合金镐", "minecraft:netherite_pickaxe"],
  ["下界合金斧", "minecraft:netherite_axe"], ["下界合金锹", "minecraft:netherite_shovel"],
  ["下界合金锄", "minecraft:netherite_hoe"],
  ["下界合金头盔", "minecraft:netherite_helmet"], ["下界合金胸甲", "minecraft:netherite_chestplate"],
  ["下界合金护腿", "minecraft:netherite_leggings"], ["下界合金靴子", "minecraft:netherite_boots"],
  ["铁剑", "minecraft:iron_sword"], ["铁镐", "minecraft:iron_pickaxe"],
  ["铁斧", "minecraft:iron_axe"], ["铁锹", "minecraft:iron_shovel"],
  ["铁头盔", "minecraft:iron_helmet"], ["铁胸甲", "minecraft:iron_chestplate"],
  ["铁护腿", "minecraft:iron_leggings"], ["铁靴子", "minecraft:iron_boots"],
  ["面包", "minecraft:bread"], ["苹果", "minecraft:apple"],
  ["金苹果", "minecraft:golden_apple"], ["附魔金苹果", "minecraft:enchanted_golden_apple"],
  ["熟猪排", "minecraft:cooked_porkchop"], ["牛排", "minecraft:cooked_beef"],
  ["熟鸡肉", "minecraft:cooked_chicken"], ["熟鳕鱼", "minecraft:cooked_cod"],
  ["胡萝卜", "minecraft:carrot"], ["马铃薯", "minecraft:potato"],
  ["烤马铃薯", "minecraft:baked_potato"], ["小麦", "minecraft:wheat"],
  ["西瓜片", "minecraft:melon_slice"], ["甜浆果", "minecraft:sweet_berries"],
  ["蛋糕", "minecraft:cake"], ["曲奇", "minecraft:cookie"],
  ["蜂蜜瓶", "minecraft:honey_bottle"], ["蘑菇煲", "minecraft:mushroom_stew"],
  ["骨粉", "minecraft:bone_meal"], ["书与笔", "minecraft:writable_book"],
  ["成书", "minecraft:written_book"], ["附魔书", "minecraft:enchanted_book"],
  ["命令方块", "minecraft:command_block"], ["信标", "minecraft:beacon"],
  ["不死图腾", "minecraft:totem_of_undying"], ["命名牌", "minecraft:name_tag"],
  ["鞍", "minecraft:saddle"], ["拴绳", "minecraft:lead"],
  ["红石中继器", "minecraft:repeater"], ["红石比较器", "minecraft:comparator"],
  ["活塞", "minecraft:piston"], ["黏性活塞", "minecraft:sticky_piston"],
  ["观察者", "minecraft:observer"], ["漏斗", "minecraft:hopper"],
  ["TNT", "minecraft:tnt"], ["烟花之星", "minecraft:firework_star"],
  ["药水", "minecraft:potion"], ["喷溅药水", "minecraft:splash_potion"],
  ["滞留药水", "minecraft:lingering_potion"]
];
// 常见实体
var CMD_ENTITIES = [
  ["牛", "minecraft:cow"], ["羊", "minecraft:sheep"], ["猪", "minecraft:pig"],
  ["鸡", "minecraft:chicken"], ["马", "minecraft:horse"],
  ["驴", "minecraft:donkey"], ["骡", "minecraft:mule"],
  ["狼", "minecraft:wolf"], ["猫", "minecraft:cat"], ["豹猫", "minecraft:ocelot"],
  ["鹦鹉", "minecraft:parrot"], ["兔子", "minecraft:rabbit"],
  ["狐狸", "minecraft:fox"], ["熊猫", "minecraft:panda"],
  ["蜜蜂", "minecraft:bee"], ["海豚", "minecraft:dolphin"],
  ["羊驼", "minecraft:llama"], ["行商羊驼", "minecraft:trader_llama"],
  ["海龟", "minecraft:turtle"], ["鳕鱼", "minecraft:cod"],
  ["鲑鱼", "minecraft:salmon"], ["河豚", "minecraft:pufferfish"],
  ["热带鱼", "minecraft:tropical_fish"], ["鱿鱼", "minecraft:squid"],
  ["发光鱿鱼", "minecraft:glow_squid"], ["蝌蚪", "minecraft:tadpole"],
  ["青蛙", "minecraft:frog"],
  ["村民", "minecraft:villager"], ["流浪商人", "minecraft:wandering_trader"],
  ["僵尸村民", "minecraft:zombie_villager"],
  ["僵尸", "minecraft:zombie"], ["尸壳", "minecraft:husk"],
  ["溺尸", "minecraft:drowned"], ["骷髅", "minecraft:skeleton"],
  ["流浪者", "minecraft:stray"], ["凋零骷髅", "minecraft:wither_skeleton"],
  ["苦力怕", "minecraft:creeper"], ["末影人", "minecraft:enderman"],
  ["末影螨", "minecraft:endermite"], ["蜘蛛", "minecraft:spider"],
  ["洞穴蜘蛛", "minecraft:cave_spider"], ["史莱姆", "minecraft:slime"],
  ["岩浆怪", "minecraft:magma_cube"], ["蠹虫", "minecraft:silverfish"],
  ["女巫", "minecraft:witch"], ["卫道士", "minecraft:vindicator"],
  ["唤魔者", "minecraft:evoker"], ["掠夺者", "minecraft:pillager"],
  ["劫掠兽", "minecraft:ravager"], ["幻翼", "minecraft:phantom"],
  ["烈焰人", "minecraft:blaze"], ["恶魂", "minecraft:ghast"],
  ["岩浆怪", "minecraft:magma_cube"], ["末影龙", "minecraft:ender_dragon"],
  ["凋零", "minecraft:wither"], ["铁傀儡", "minecraft:iron_golem"],
  ["雪傀儡", "minecraft:snow_golem"], ["悦灵", "minecraft:allay"],
  ["监守者", "minecraft:warden"], ["猪灵", "minecraft:piglin"],
  ["猪灵蛮兵", "minecraft:piglin_brute"], ["疣猪兽", "minecraft:hoglin"],
  ["僵尸疣猪兽", "minecraft:zoglin"], ["炽兽", "minecraft:strider"],
  ["山羊", "minecraft:goat"], ["嗅探兽", "minecraft:sniffer"],
  ["骆驼", "minecraft:camel"], ["犰狳", "minecraft:armadillo"],
  ["弩鸡", "minecraft:breeze"], ["旋风人", "minecraft:breeze_wind_charge"],
  ["闪电苦力怕", "minecraft:creeper"], ["僵尸马", "minecraft:zombie_horse"],
  ["骷髅马", "minecraft:skeleton_horse"]
];
// 药水效果
var CMD_EFFECTS = [
  ["速度", "minecraft:speed"], ["缓慢", "minecraft:slowness"],
  ["急迫", "minecraft:haste"], ["挖掘疲劳", "minecraft:mining_fatigue"],
  ["力量", "minecraft:strength"], ["瞬间治疗", "minecraft:instant_health"],
  ["瞬间伤害", "minecraft:instant_damage"], ["跳跃提升", "minecraft:jump_boost"],
  ["反胃", "minecraft:nausea"], ["生命恢复", "minecraft:regeneration"],
  ["抗性提升", "minecraft:resistance"], ["防火", "minecraft:fire_resistance"],
  ["水下呼吸", "minecraft:water_breathing"], ["隐身", "minecraft:invisibility"],
  ["失明", "minecraft:blindness"], ["夜视", "minecraft:night_vision"],
  ["饥饿", "minecraft:hunger"], ["虚弱", "minecraft:weakness"],
  ["中毒", "minecraft:poison"], ["凋零", "minecraft:wither"],
  ["生命提升", "minecraft:health_boost"], ["吸收", "minecraft:absorption"],
  ["饱食", "minecraft:saturation"], ["发光", "minecraft:glowing"],
  ["飘浮", "minecraft:levitation"], ["幸运", "minecraft:luck"],
  ["霉运", "minecraft:unluck"], ["缓降", "minecraft:slow_falling"],
  ["海豚的恩惠", "minecraft:dolphins_grace"], ["潮涌能量", "minecraft:conduit_power"]
];
// 常见方块
var CMD_BLOCKS = [
  ["石头", "minecraft:stone"], ["花岗岩", "minecraft:granite"],
  ["闪长岩", "minecraft:diorite"], ["安山岩", "minecraft:andesite"],
  ["圆石", "minecraft:cobblestone"], ["深板岩", "minecraft:deepslate"],
  ["深板岩圆石", "minecraft:cobbled_deepslate"], ["凝灰岩", "minecraft:tuff"],
  ["草方块", "minecraft:grass_block"], ["泥土", "minecraft:dirt"],
  ["砂土", "minecraft:coarse_dirt"], ["砂砾", "minecraft:gravel"],
  ["沙子", "minecraft:sand"], ["红沙", "minecraft:red_sand"],
  ["红沙石", "minecraft:red_sandstone"], ["砂岩", "minecraft:sandstone"],
  ["橡木原木", "minecraft:oak_log"], ["橡木木板", "minecraft:oak_planks"],
  ["橡树树叶", "minecraft:oak_leaves"], ["橡木树苗", "minecraft:oak_sapling"],
  ["白桦原木", "minecraft:birch_log"], ["白桦木板", "minecraft:birch_planks"],
  ["白桦树叶", "minecraft:birch_leaves"],
  ["云杉原木", "minecraft:spruce_log"], ["云杉木板", "minecraft:spruce_planks"],
  ["金合欢原木", "minecraft:acacia_log"], ["金合欢木板", "minecraft:acacia_planks"],
  ["深色橡木原木", "minecraft:dark_oak_log"], ["深色橡木木板", "minecraft:dark_oak_planks"],
  ["樱花原木", "minecraft:cherry_log"], ["樱花木板", "minecraft:cherry_planks"],
  ["竹子", "minecraft:bamboo"], ["竹笋", "minecraft:bamboo_sapling"],
  ["玻璃", "minecraft:glass"], ["玻璃板", "minecraft:glass_pane"],
  ["砖块", "minecraft:bricks"], ["石砖", "minecraft:stone_bricks"],
  ["苔石砖", "minecraft:mossy_stone_bricks"], ["裂纹石砖", "minecraft:cracked_stone_bricks"],
  ["深板岩砖", "minecraft:deepslate_bricks"], ["下界砖块", "minecraft:nether_bricks"],
  ["砂岩", "minecraft:sandstone"], ["平滑砂岩", "minecraft:smooth_sandstone"],
  ["石英块", "minecraft:quartz_block"], ["平滑石英块", "minecraft:smooth_quartz"],
  ["紫珀块", "minecraft:purpur_block"], ["末地石", "minecraft:end_stone"],
  ["黑曜石", "minecraft:obsidian"], ["哭泣的黑曜石", "minecraft:crying_obsidian"],
  ["下界合金块", "minecraft:netherite_block"], ["钻石块", "minecraft:diamond_block"],
  ["金块", "minecraft:gold_block"], ["铁块", "minecraft:iron_block"],
  ["绿宝石块", "minecraft:emerald_block"], ["红石块", "minecraft:redstone_block"],
  ["青金石块", "minecraft:lapis_block"], ["煤炭块", "minecraft:coal_block"],
  ["冰", "minecraft:ice"], ["浮冰", "minecraft:packed_ice"],
  ["蓝冰", "minecraft:blue_ice"], ["雪块", "minecraft:snow_block"],
  ["雪层", "minecraft:snow"], ["岩浆块", "minecraft:magma_block"],
  ["水", "minecraft:water"], ["熔岩", "minecraft:lava"],
  ["工作台", "minecraft:crafting_table"], ["熔炉", "minecraft:furnace"],
  ["高炉", "minecraft:blast_furnace"], ["烟熏炉", "minecraft:smoker"],
  ["箱子", "minecraft:chest"], ["陷阱箱", "minecraft:trapped_chest"],
  ["末影箱", "minecraft:ender_chest"], ["木桶", "minecraft:barrel"],
  ["信标", "minecraft:beacon"], ["海晶灯", "minecraft:sea_lantern"],
  ["海晶石", "minecraft:prismarine"], ["海晶石砖", "minecraft:prismarine_bricks"],
  ["暗海晶石", "minecraft:dark_prismarine"],
  ["火把", "minecraft:torch"], ["灵魂火把", "minecraft:soul_torch"],
  ["红石火把", "minecraft:redstone_torch"], ["红石粉", "minecraft:redstone_wire"],
  ["红石灯", "minecraft:redstone_lamp"], ["拉杆", "minecraft:lever"],
  ["石按钮", "minecraft:stone_button"], ["木按钮", "minecraft:oak_button"],
  ["石压力板", "minecraft:stone_pressure_plate"], ["木压力板", "minecraft:oak_pressure_plate"],
  ["红石中继器", "minecraft:repeater"], ["红石比较器", "minecraft:comparator"],
  ["活塞", "minecraft:piston"], ["黏性活塞", "minecraft:sticky_piston"],
  ["观察者", "minecraft:observer"], ["漏斗", "minecraft:hopper"],
  ["投掷器", "minecraft:dropper"], ["发射器", "minecraft:dispatcher"],
  ["TNT", "minecraft:tnt"], ["营火", "minecraft:campfire"],
  ["灵魂营火", "minecraft:soul_campfire"], ["干草块", "minecraft:hay_block"],
  ["南瓜", "minecraft:pumpkin"], ["南瓜灯", "minecraft:jack_o_lantern"],
  ["西瓜", "minecraft:melon"], ["蛋糕", "minecraft:cake"],
  ["蜂蜜块", "minecraft:honey_block"], ["蜂巢", "minecraft:honeycomb_block"],
  ["蜂箱", "minecraft:beehive"], ["蜂巢（自然）", "minecraft:bee_nest"],
  ["蘑菇方块", "minecraft:red_mushroom_block"], ["蘑菇", "minecraft:red_mushroom"],
  ["菌丝", "minecraft:mycelium"], ["灰化土", "minecraft:podzol"],
  ["菌岩", "minecraft:netherrack"], ["灵魂沙", "minecraft:soul_sand"],
  ["灵魂土", "minecraft:soul_soil"], ["萤石", "minecraft:glowstone"],
  ["末地烛", "minecraft:end_rod"], ["基岩", "minecraft:bedrock"],
  ["重生锚", "minecraft:respawn_anchor"], ["哭泣黑曜石", "minecraft:crying_obsidian"],
  ["白混凝土", "minecraft:white_concrete"], ["白陶瓦", "minecraft:white_terracotta"],
  ["白羊毛", "minecraft:white_wool"], ["白床", "minecraft:white_bed"],
  ["黑混凝土", "minecraft:black_concrete"], ["黑陶瓦", "minecraft:black_terracotta"],
  ["黑羊毛", "minecraft:black_wool"], ["黑床", "minecraft:black_bed"],
  ["红混凝土", "minecraft:red_concrete"], ["红陶瓦", "minecraft:red_terracotta"],
  ["红羊毛", "minecraft:red_wool"], ["红床", "minecraft:red_bed"],
  ["蓝混凝土", "minecraft:blue_concrete"], ["蓝陶瓦", "minecraft:blue_terracotta"],
  ["蓝羊毛", "minecraft:blue_wool"], ["蓝床", "minecraft:blue_bed"],
  ["绿混凝土", "minecraft:green_concrete"], ["绿陶瓦", "minecraft:green_terracotta"],
  ["绿羊毛", "minecraft:green_wool"], ["绿床", "minecraft:green_bed"],
  ["黄混凝土", "minecraft:yellow_concrete"], ["黄陶瓦", "minecraft:yellow_terracotta"],
  ["黄羊毛", "minecraft:yellow_wool"], ["黄床", "minecraft:yellow_bed"],
  ["书架", "minecraft:bookshelf"], ["附魔台", "minecraft:enchanting_table"],
  ["铁栅栏", "minecraft:iron_bars"], ["玻璃板", "minecraft:glass_pane"],
  ["橡木栅栏", "minecraft:oak_fence"], ["橡木栅栏门", "minecraft:oak_fence_gate"],
  ["橡木门", "minecraft:oak_door"], ["橡木活板门", "minecraft:oak_trapdoor"],
  ["梯子", "minecraft:ladder"], ["铁门", "minecraft:iron_door"],
  ["铁活板门", "minecraft:iron_trapdoor"], ["脚手架", "minecraft:scaffolding"]
];

// ===== 自定义积木（JSON 定义）=====

// V3.41b：多语言消息注入——按当前语言写入 Blockly.Msg（积木 message/tooltip 的 %{} 与内置右键菜单 displayText
// 都从 Blockly.Msg 读，写一次即可全局生效）。消息变量另存供积木数组直接引用（dropdown options 不支持 %{}）。
(function () {
  var M = Blockly.Msg;
  M["I18N_BLK_PICTURE"] = I18N.t("blk.picture");
  M["I18N_BLK_VIDEO"] = I18N.t("blk.video");
  M["I18N_TT_PICTURE"] = I18N.t("block.picture.tooltip");
  M["I18N_TT_VIDEO"] = I18N.t("block.video.tooltip");
  // 内置右键菜单（V3.37 汉化升级为多语言；displayText 运行时读 Msg，切语言后随页面刷新生效）
  M["UNDO"] = I18N.t("ctx.undo");
  M["REDO"] = I18N.t("ctx.redo");
  M["CLEAN_UP"] = I18N.t("ctx.clean");
  M["COLLAPSE_BLOCK"] = I18N.t("ctx.colb");
  M["EXPAND_BLOCK"] = I18N.t("ctx.expb");
  M["COLLAPSE_ALL"] = I18N.t("ctx.cola");
  M["EXPAND_ALL"] = I18N.t("ctx.expa");
  M["DELETE_BLOCK"] = I18N.t("ctx.delb");
  M["DELETE_X_BLOCKS"] = I18N.t("ctx.delx");
  M["DUPLICATE_BLOCK"] = I18N.t("ctx.dup");
  M["HELP"] = I18N.t("ctx.help");
  M["ENABLE_BLOCK"] = I18N.t("ctx.en");
  M["DISABLE_BLOCK"] = I18N.t("ctx.dis");
  M["ADD_COMMENT"] = I18N.t("ctx.addc");
  M["REMOVE_COMMENT"] = I18N.t("ctx.remc");
  M["INLINE_INPUTS"] = I18N.t("ctx.inline");
  M["EXTERNAL_INPUTS"] = I18N.t("ctx.external");
})();

// V3.39 Extensions（⚠️曾被外部改动覆盖丢失，2026-11-03 恢复——积木 JSON 的 extensions 引用若悬空，
// 创建积木抛 InvalidExtensionError，整个"窗口配置"分类积木会叠在 (0,0)）：
// Blockly 自定义积木的 JS 逻辑（显隐/菜单/事件）必须走 Extensions.register，JSON 定义里的函数字段会被静默忽略。
Blockly.Extensions.register("cb_color_custom_swatch", function () {
  var self = this;
  var hexField = self.getField("CUSTOM_HEX");
  var swatch = self.getField("COLOR_SWATCH");
  function updateSwatch() {
    if (!swatch) return;
    var hex = (self.getFieldValue("CUSTOM_HEX") || "FF55AA").trim().toUpperCase().replace(/^#/, "");
    if (hex.length === 8) hex = hex.slice(2);
    if (!/^[0-9A-F]{6}$/.test(hex)) hex = "FF55AA";
    var uri = "data:image/svg+xml,%3Csvg%20xmlns='http://www.w3.org/2000/svg'%20width='18'%20height='18'%3E%3Crect%20width='18'%20height='18'%20fill='%23" + hex + "'%20stroke='%23000'/%3E%3C/svg%3E";
    swatch.setValue(uri);
  }
  function syncVisibility() {
    var isCustom = (self.getFieldValue("COLOR") || "0xFFFFFFFF") === "CUSTOM";
    if (hexField && hexField.setVisible) hexField.setVisible(isCustom);
    if (swatch && swatch.setVisible) swatch.setVisible(isCustom);
    if (isCustom) updateSwatch();
  }
  syncVisibility();
  var colorField = self.getField("COLOR");
  if (colorField) {
    colorField.onChange = function () { syncVisibility(); };
  }
  if (hexField) {
    hexField.onChange = function () {
      if ((self.getFieldValue("COLOR") || "") === "CUSTOM") updateSwatch();
    };
  }
  if (swatch && swatch.setOnClickHandler) {
    swatch.setOnClickHandler(function () {
      if (typeof openColorPickerForBlock === "function") openColorPickerForBlock(self);
    });
  }
});

// 黑屏积木：选「主窗口」时隐藏窗口编号输入框，选「小窗口」才显示
Blockly.Extensions.register("cb_suppress_id_visibility", function () {
  var self = this;
  var idField = self.getInput("ID");
  function syncVisibility() {
    var isWin = (self.getFieldValue("TARGET") || "MAIN") === "WIN";
    if (idField && idField.setVisible) idField.setVisible(isWin);
  }
  syncVisibility();
  var targetField = self.getField("TARGET");
  if (targetField) targetField.onChange = function () { syncVisibility(); };
});

// 区域效果积木：旋转选「手动角度」时才显示度数输入框
Blockly.Extensions.register("cb_region_deg_visibility", function () {
  var self = this;
  var degField = self.getInput("DEG");
  function syncVisibility() {
    var isManual = (self.getFieldValue("ROT") || "0") === "MANUAL";
    if (degField && degField.setVisible) degField.setVisible(isManual);
  }
  syncVisibility();
  var rotField = self.getField("ROT");
  if (rotField) rotField.onChange = function () { syncVisibility(); };
});

// 窗口效果积木：仅「缩放 / 旋转 手动角度」时显示数值输入框
Blockly.Extensions.register("cb_effect_val_visibility", function () {
  var self = this;
  var valField = self.getInput("VAL");
  function syncVisibility() {
    var eff = self.getFieldValue("EFFECT") || "SCALE";
    var needVal = eff === "SCALE" || eff === "ROT_MANUAL";
    if (valField && valField.setVisible) valField.setVisible(needVal);
  }
  syncVisibility();
  var effField = self.getField("EFFECT");
  if (effField) effField.onChange = function () { syncVisibility(); };
});

// 任务栏分组积木：右键专属菜单（从文件选择图标 / 清空图标）
Blockly.Extensions.register("cb_taskbar_icon_menu", function () {
  var self = this;
  this.customContextMenu = function (options) {
    options.push({
      text: I18N.t("menu.pickIcon"),
      enabled: true,
      callback: function () {
        showIconPicker(function (name) {
          self.setFieldValue(name, "ICON");
        });
      }
    });
    options.push({
      text: I18N.t("menu.clearIcon"),
      enabled: true,
      callback: function () {
        self.setFieldValue("", "ICON");
      }
    });
  };
});

Blockly.common.defineBlocksWithJsonArray([
  // ========== 输入/输出（扩充版）==========
  {
    "type": "cb_cin",
    "message0": "读取输入 %1",
    "args0": [{ "type": "field_dropdown", "name": "CHANNEL", "options": CHANNELS }],
    "output": "Number", "colour": 230,
    "tooltip": "读取某面邻居朝本方块发出的红石强度 (0-15)"
  },
  {
    "type": "cb_cin_all",
    "message0": "读取所有面最大值",
    "output": "Number", "colour": 230,
    "tooltip": "读取所有6个面的红石强度，返回最大的那个"
  },
  {
    "type": "cb_input_changed",
    "message0": "输入变化? %1",
    "args0": [{ "type": "field_dropdown", "name": "CHANNEL", "options": CHANNELS }],
    "output": "Boolean", "colour": 230,
    "tooltip": "检测某面输入是否与上次调用时不同（边沿检测/按钮去抖）。按一次按钮只触发一次，不会因信号持续高电平被识别为多次按下"
  },

  // ========== 字符串数组（一维）==========
  {
    "type": "cb_set_string",
    "message0": "设文本 %1 为 %2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "名字" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "存一个持久字符串"
  },
  {
    "type": "cb_get_string",
    "message0": "取文本 %1",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "名字" }],
    "output": "String", "colour": 330,
    "tooltip": "读取之前存的字符串，没存过返回空文本"
  },
  {
    "type": "cb_array_add",
    "message0": "数组 %1 添加 %2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "数组1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "往字符串数组末尾追加一个元素（允许重复）"
  },
  {
    "type": "cb_array_add_once",
    "message0": "数组 %1 去重添加 %2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "数组1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "只有数组里还没有时才添加（去重）"
  },
  {
    "type": "cb_array_remove",
    "message0": "数组 %1 移除 %2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "数组1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "从数组里删掉第一个匹配项"
  },
  {
    "type": "cb_array_clear",
    "message0": "清空数组 %1",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "数组1" }],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "清空整个字符串数组"
  },
  {
    "type": "cb_array_size",
    "message0": "数组 %1 长度",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "数组1" }],
    "output": "Number", "colour": 330,
    "tooltip": "数组里有几个元素"
  },
  {
    "type": "cb_array_get",
    "message0": "数组 %1 第 %2 个",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "数组1" },
      { "type": "input_value", "name": "IDX", "check": "Number" }
    ],
    "output": "String", "colour": 330,
    "tooltip": "取第 N 个元素（从 0 开始），越界返回空文本"
  },
  {
    "type": "cb_array_find",
    "message0": "数组 %1 中 %2 的位置",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "数组1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "output": "Number", "colour": 330,
    "tooltip": "返回位置（从 0 开始），不在数组里返回 -1"
  },
  {
    "type": "cb_array_join",
    "message0": "数组 %1 用 %2 连接",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "数组1" },
      { "type": "input_value", "name": "SEP", "check": "String" }
    ],
    "output": "String", "colour": 330,
    "tooltip": "把数组拼成一段文字，如用「、」连成 张三、李四"
  },

  // ========== 字符串二维数组（行 × 列，小齿轮加行）==========
  {
    "type": "cb_array2d_init",
    "message0": "创建二维数组 %1 行数 %2 列数 %3",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "表格1" },
      { "type": "field_input", "name": "ROWS", "text": "3" },
      { "type": "field_input", "name": "COLS", "text": "3" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "创建行数×列数的方形二维数组：直接填行数和列数，下面自动出现对应的格子（每行标第几行），不用再点齿轮加行"
  },
  {
    "type": "cb_array2d_set",
    "message0": "二维数组 %1 第 %2 行 第 %3 列 设为 %4",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "表格1" },
      { "type": "input_value", "name": "ROW", "check": "Number" },
      { "type": "input_value", "name": "COL", "check": "Number" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "写入某个格子（行、列都从 0 起），行或列不够会自动补空"
  },
  {
    "type": "cb_array2d_get",
    "message0": "二维数组 %1 第 %2 行 第 %3 列",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "表格1" },
      { "type": "input_value", "name": "ROW", "check": "Number" },
      { "type": "input_value", "name": "COL", "check": "Number" }
    ],
    "output": "String", "colour": 330,
    "tooltip": "读某个格子，越界返回空文本"
  },
  {
    "type": "cb_array2d_rows",
    "message0": "二维数组 %1 行数",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "表格1" }],
    "output": "Number", "colour": 330,
    "tooltip": "有几行"
  },
  {
    "type": "cb_array2d_cols",
    "message0": "二维数组 %1 列数",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "表格1" }],
    "output": "Number", "colour": 330,
    "tooltip": "有几列"
  },
  {
    "type": "cb_array2d_find",
    "message0": "二维数组 %1 中 %2 所在行",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "表格1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "output": "Number", "colour": 330,
    "tooltip": "在整张表里查找，返回行号（0 起），找不到返回 -1"
  },
  {
    "type": "cb_array2d_row_join",
    "message0": "二维数组 %1 第 %2 行 用 %3 连接",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "表格1" },
      { "type": "input_value", "name": "ROW", "check": "Number" },
      { "type": "input_value", "name": "SEP", "check": "String" }
    ],
    "output": "String", "colour": 330,
    "tooltip": "把某一行拼成一段文字"
  },
  {
    "type": "cb_array2d_clear",
    "message0": "清空二维数组 %1",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "表格1" }],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "清空整张表"
  },

  // ========== 玩家（识别谁按了按钮）==========
  {
    "type": "cb_nearest_player",
    "message0": "最近的玩家名",
    "output": "String", "colour": 20,
    "tooltip": "离代码方块最近的玩家名字（64格内），没人返回空文本。用来判断是谁按了按钮"
  },
  {
    "type": "cb_nearest_player_r",
    "message0": "半径 %1 内最近的玩家名",
    "args0": [{ "type": "input_value", "name": "R", "check": "Number" }],
    "output": "String", "colour": 20,
    "tooltip": "限定半径（格）内找最近的玩家"
  },
  {
    "type": "cb_player_count",
    "message0": "附近玩家数",
    "output": "Number", "colour": 20,
    "tooltip": "代码方块 64 格内有多少玩家"
  },
  {
    "type": "cb_who_used",
    "message0": "谁按过 相对位置 X%1 Y%2 Z%3",
    "args0": [
      { "type": "input_value", "name": "DX", "check": "Number" },
      { "type": "input_value", "name": "DY", "check": "Number" },
      { "type": "input_value", "name": "DZ", "check": "Number" }
    ],
    "output": "String", "colour": 20,
    "tooltip": "精确识别：谁右键按过这个位置的方块（按钮装西面就填 X=-1,Y=0,Z=0）。不靠距离猜，多人围在一起也只认真正按下去的那个"
  },
  {
    "type": "cb_who_used_nearby",
    "message0": "谁按过 半径 %1 内的方块",
    "args0": [{ "type": "input_value", "name": "R", "check": "Number" }],
    "output": "String", "colour": 20,
    "tooltip": "省事版：不用算坐标，直接问「附近这圈里刚才是谁按的」（取时间最新的那个）"
  },
  {
    "type": "cb_cmd_as",
    "message0": "以玩家 %1 身份执行命令 %2",
    "args0": [
      { "type": "input_value", "name": "NAME", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 290,
    "tooltip": "以该玩家身份+最高权限执行命令：命令里的 @s 指向他，且不需要他是 OP、服务器开命令也能用"
  },

  // ========== execute 条件判断（带返回值）==========
  {
    "type": "cb_cmd_test",
    "message0": "命令成立? %1",
    "args0": [{ "type": "input_value", "name": "CMD", "check": "String" }],
    "output": "Boolean", "colour": 45,
    "tooltip": "专用于 execute 条件判断：条件成立返回真，不成立返回假。例：execute if block ~ ~1 ~ minecraft:stone"
  },
  {
    "type": "cb_cmd_result",
    "message0": "执行命令 %1 取结果",
    "args0": [{ "type": "input_value", "name": "CMD", "check": "String" }],
    "output": "Number", "colour": 45,
    "tooltip": "返回命令结果数值：0=条件不成立/失败，1=成功，其他=store result 取到的数（如 data get、scoreboard get）"
  },
  {
    "type": "cb_cmd_result_as",
    "message0": "以玩家 %1 执行命令 %2 取结果",
    "args0": [
      { "type": "input_value", "name": "NAME", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "output": "Number", "colour": 45,
    "tooltip": "以该玩家身份执行并取结果值（@s 指向他，权限最高）"
  },

  // ========== 记分板读写（getScore / setScore / addScore）==========
  {
    "type": "cb_get_score",
    "message0": "读分数 目标 %1 玩家 %2",
    "args0": [
      { "type": "field_input", "name": "OBJ", "text": "money" },
      { "type": "input_value", "name": "PLAYER", "check": "String" }
    ],
    "output": "Number", "colour": 200,
    "tooltip": "读取某玩家在某个记分板目标上的分数，查不到返回 0（最高权限，服务器禁用命令也能读）"
  },
  {
    "type": "cb_set_score",
    "message0": "设分数 目标 %1 玩家 %2 分数 %3",
    "args0": [
      { "type": "field_input", "name": "OBJ", "text": "money" },
      { "type": "input_value", "name": "PLAYER", "check": "String" },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 200,
    "tooltip": "设置某玩家在记分板目标上的分数（目标不存在会自动建 dummy 目标）"
  },
  {
    "type": "cb_add_score",
    "message0": "改分数 目标 %1 玩家 %2 增减 %3",
    "args0": [
      { "type": "field_input", "name": "OBJ", "text": "money" },
      { "type": "input_value", "name": "PLAYER", "check": "String" },
      { "type": "input_value", "name": "DELTA", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 200,
    "tooltip": "给某玩家在记分板目标上的分数增减，填负数即减（目标不存在会自动建 dummy 目标）"
  },

  // ========== execute 条件命令（独立板块，专做判断）==========
  {
    "type": "cb_exec_if_block",
    "message0": "execute 若方块 相对 %1 %2 %3 是 %4 则运行 %5",
    "args0": [
      { "type": "field_input", "name": "DX", "text": "0" },
      { "type": "field_input", "name": "DY", "text": "0" },
      { "type": "field_input", "name": "DZ", "text": "0" },
      { "type": "input_value", "name": "BLOCK", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute if block ~dx ~dy ~dz <方块ID> run <命令>：检测代码方块附近某方块是否为指定方块（坐标相对方块中心，0 0 0=自身）。例：头顶是石头则 say hi"
  },
  {
    "type": "cb_exec_if_entity",
    "message0": "execute 若存在实体 %1 则运行 %2",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute if entity <选择器> run <命令>：如 @a、@p、@e[type=minecraft:player]"
  },
  {
    "type": "cb_exec_unless_entity",
    "message0": "execute 若不存在实体 %1 则运行 %2",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute unless entity <选择器> run <命令>：实体不存在时才执行"
  },
  {
    "type": "cb_exec_if_items",
    "message0": "execute 若实体 %1 槽位 %2 含物品 %3 则运行 %4",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "SLOT", "check": "String" },
      { "type": "input_value", "name": "ITEM", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute if items entity <选择器> <槽位> <物品> run <命令>：槽位如 weapon.mainhand，物品如 minecraft:diamond"
  },
  {
    "type": "cb_exec_if_predicate",
    "message0": "execute 若谓词 %1 成立 则运行 %2",
    "args0": [
      { "type": "input_value", "name": "PRED", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute if predicate <谓词资源位置> run <命令>：用数据包谓词做复杂判断"
  },
  {
    "type": "cb_exec_as_at",
    "message0": "execute 以 %1 身份 在其位置运行 %2",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute as <选择器> at @s run <命令>：命令以该实体为执行者、在其坐标/朝向执行（@s 指向他）"
  },
  {
    "type": "cb_exec_as",
    "message0": "execute 以 %1 身份运行 %2",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute as <选择器> run <命令>：只改执行者（@s 指向他），不改执行位置。例：as @a run say hi 让所有玩家说 hi"
  },
  {
    "type": "cb_exec_at",
    "message0": "execute 在 %1 位置运行 %2",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute at <选择器> run <命令>：只改执行位置/朝向/维度，不改执行者。例：at @p run setblock ~ ~ ~ stone 在玩家脚下放石头"
  },
  {
    "type": "cb_exec_positioned",
    "message0": "execute 在坐标 %1 %2 %3 运行 %4",
    "args0": [
      { "type": "field_input", "name": "X", "text": "0" },
      { "type": "field_input", "name": "Y", "text": "0" },
      { "type": "field_input", "name": "Z", "text": "0" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute positioned <x> <y> <z> run <命令>：在指定世界坐标执行（可写 ~ ~1 ~ 相对坐标）"
  },
  {
    "type": "cb_exec_store_result",
    "message0": "execute 存结果到 玩家 %1 记分板 %2 运行 %3",
    "args0": [
      { "type": "input_value", "name": "PLAYER", "check": "String" },
      { "type": "field_input", "name": "OBJ", "text": "result" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute store result score <玩家> <记分板目标> run <命令>：把命令的返回值存进记分板。例：存 /list 的在线人数"
  },
  {
    "type": "cb_exec_if_score",
    "message0": "execute 若 玩家 %1 记分板 %2 %3 %4 则运行 %5",
    "args0": [
      { "type": "input_value", "name": "PLAYER", "check": "String" },
      { "type": "field_input", "name": "OBJ", "text": "money" },
      { "type": "field_dropdown", "name": "OP", "options": [["等于", "="], ["大于", ">"], ["大于等于", ">="], ["小于", "<"], ["小于等于", "<="]] },
      { "type": "input_value", "name": "VALUE", "check": "Number" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute if score <玩家> <目标> <比较符> <数值> run <命令>：用记分板分数做条件判断（若想用字符串数组替代记分板判断，用「名单包含」积木）"
  },
  {
    "type": "cb_array_contains",
    "message0": "名单 %1 包含 %2 ?",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "名单1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "output": "Boolean", "colour": 330,
    "tooltip": "字符串数组（名单）是否含有某个值，返回 true/false，可直接接 if 积木——这是字符串数组最常见的「判断」用法"
  },
  {
    "type": "cb_exec_if_array_value",
    "message0": "execute 若名单 %1 包含 %2 则运行 %3",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "名单1" },
      { "type": "input_value", "name": "VALUE", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "若字符串数组（名单）里含有指定值，则运行命令——通用版，值不限玩家名。用字符串数组做判断，无需记分板"
  },
  {
    "type": "cb_exec_unless_array",
    "message0": "execute 若名单 %1 不包含 %2 则运行 %3",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "名单1" },
      { "type": "input_value", "name": "VALUE", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "若字符串数组（名单）里不含有指定值，则运行命令——字符串数组做反向判断，替代记分板"
  },
  {
    "type": "cb_value_changed",
    "message0": "值变化? 键 %1 当前值 %2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "myKey" },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "output": "Boolean", "colour": 230,
    "tooltip": "通用边沿检测：当「当前值」与上次用同一个「键」调用时的记录不同才返回真。适合按钮去抖/状态变化监控——按钮没弹起来不会被重复识别第二次。键用字符串，不同监控对象用不同名字"
  },
  {
    "type": "cb_cout",
    "message0": "输出到 %1 强度 %2",
    "args0": [
      { "type": "field_dropdown", "name": "CHANNEL", "options": CHANNELS },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 160,
    "tooltip": "向某面输出红石强度"
  },
  {
    "type": "cb_cout_all",
    "message0": "向所有面输出 %1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "Number" }],
    "previousStatement": null, "nextStatement": null, "colour": 160,
    "tooltip": "向所有6个面同时输出相同强度"
  },
  {
    "type": "cb_debug_inputs",
    "message0": "调试: 打印所有输入通道",
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "在聊天框打印 6 个方向当前的红石输入强度，用于确认拉杆/压力板到底接在哪一面（排除自身输出反馈）"
  },

  // ========== 变量 ==========
  {
    "type": "cb_var_get",
    "message0": "变量 %1",
    "args0": [{ "type": "field_input", "name": "NAME", "text": "x" }],
    "output": "Number", "colour": 330
  },
  {
    "type": "cb_var_decl",
    "message0": "定义 int %1 = %2",
    "args0": [
      { "type": "field_input", "name": "NAME", "text": "x" },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330
  },
  {
    "type": "cb_assign",
    "message0": "赋值 %1 = %2",
    "args0": [
      { "type": "field_input", "name": "NAME", "text": "x" },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330
  },

  // ========== 逻辑 / 位运算 ==========
  {
    "type": "cb_negate",
    "message0": "取反 %1",
    "args0": [{ "type": "field_dropdown", "name": "OP",
      "options": [["逻辑非 !", "NOT"], ["按位取反 ~", "BNOT"]] }],
    "output": "Number", "colour": 210,
    "tooltip": "逻辑非 !x（0↔1）或按位取反 ~x"
  },
  {
    "type": "cb_bitwise",
    "message0": "%1 %2 %3",
    "args0": [
      { "type": "input_value", "name": "A", "check": "Number" },
      { "type": "field_dropdown", "name": "OP", "options": [
        ["按位与 &", "&"], ["按位或 |", "|"], ["按位异或 ^", "^"],
        ["左移 <<", "<<"], ["右移 >>", ">>"], ["无符号右移 >>>", ">>>"] ] },
      { "type": "input_value", "name": "B", "check": "Number" }
    ],
    "output": "Number", "colour": 210,
    "tooltip": "位运算"
  },
  {
    "type": "cb_modulo",
    "message0": "%1 mod %2",
    "args0": [
      { "type": "input_value", "name": "A", "check": "Number" },
      { "type": "input_value", "name": "B", "check": "Number" }
    ],
    "output": "Number", "colour": 210,
    "tooltip": "取模（求余数）"
  },

  // ========== 循环 / 控制流 ==========
  {
    "type": "cb_for",
    "message0": "循环 %1 = %2 .. %3",
    "args0": [
      { "type": "field_input", "name": "VAR", "text": "i" },
      { "type": "input_value", "name": "FROM", "check": "Number" },
      { "type": "input_value", "name": "TO", "check": "Number" }
    ],
    "message1": "做 %1",
    "args1": [{ "type": "input_statement", "name": "DO" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "for 循环：从起始值到结束值反复执行"
  },
  {
    "type": "cb_while",
    "message0": "当 %1 则循环",
    "args0": [{ "type": "input_value", "name": "COND", "check": "Boolean" }],
    "message1": "做 %1",
    "args1": [{ "type": "input_statement", "name": "DO" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "while 循环：条件为真时反复执行"
  },
  {
    "type": "cb_loop_forever",
    "message0": "永久循环",
    "message1": "做 %1",
    "args1": [{ "type": "input_statement", "name": "DO" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "永久循环：无条件反复执行（while(true)）。会一直运行不停止；循环体内建议加\"等待\"积木让出CPU，否则会占满一个CPU核心"
  },
  {
    "type": "cb_do_while",
    "message0": "做 %1",
    "args0": [{ "type": "input_statement", "name": "DO" }],
    "message1": "直到 %1 为假",
    "args1": [{ "type": "input_value", "name": "COND", "check": "Boolean" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "do-while：先执行一次，再判断条件"
  },
  {
    "type": "cb_every",
    "message0": "每 %1 刻",
    "args0": [{ "type": "input_value", "name": "N", "check": "Number" }],
    "message1": "做 %1",
    "args1": [{ "type": "input_statement", "name": "DO" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "每 N tick 执行一次（定时器）"
  },
  {
    "type": "cb_sleep_ticks",
    "message0": "等待 %1 刻",
    "args0": [{ "type": "input_value", "name": "N", "check": "Number" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "协作式延时：跳过接下来 N 个 tick（不卡游戏）。1 刻≈50ms"
  },
  {
    "type": "cb_sleep_sec",
    "message0": "等待 %1 秒",
    "args0": [{ "type": "input_value", "name": "N", "check": "Number" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "等待 N 秒（实际换算为 N×20 tick）。1 秒=20 刻"
  },
  {
    "type": "cb_sleep_ms",
    "message0": "等待 %1 毫秒",
    "args0": [{ "type": "input_value", "name": "N", "check": "Number" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "等待 N 毫秒（最低 1 tick≈50ms）。用于精确短延时"
  },
  {
    "type": "cb_break",
    "message0": "跳出循环",
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "break：跳出最近的 for/while 循环"
  },
  {
    "type": "cb_continue",
    "message0": "继续下一次循环",
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "continue：跳过本次循环剩余部分，进入下一次迭代"
  },

  // ========== 数学 ==========
  {
    "type": "cb_math1",
    "message0": "%1 %2",
    "args0": [
      { "type": "field_dropdown", "name": "FN", "options": [
        ["abs 绝对值", "abs"], ["sqrt 开方", "sqrt"], ["cbrt 立方根", "cbrt"],
        ["sin 正弦", "sin"], ["cos 余弦", "cos"], ["tan 正切", "tan"],
        ["asin 反正弦", "asin"], ["acos 反余弦", "acos"], ["atan 反正切", "atan"],
        ["floor 向下取整", "floor"], ["ceil 向上取整", "ceil"],
        ["round 四舍五入", "round"], ["log 自然对数", "log"], ["log10 常用对数", "log10"],
        ["exp e的幂", "exp"], ["toRadians 度→弧度", "toRadians"], ["toDegrees 弧度→度", "toDegrees"],
        ["sign 符号(-1/0/1)", "sign"] ] },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "output": "Number", "colour": 230,
    "tooltip": "Math.<函数>(x)"
  },
  {
    "type": "cb_math2",
    "message0": "%1(%2, %3)",
    "args0": [
      { "type": "field_dropdown", "name": "FN", "options": [
        ["pow 幂", "pow"], ["min 较小", "min"], ["max 较大", "max"],
        ["hypot 斜边", "hypot"], ["atan2 极角", "atan2"],
        ["copySign 复制符号", "copySign"], ["IEEEremainder IEEE余数", "IEEEremainder"] ] },
      { "type": "input_value", "name": "A", "check": "Number" },
      { "type": "input_value", "name": "B", "check": "Number" }
    ],
    "output": "Number", "colour": 230,
    "tooltip": "Math.<函数>(a, b)"
  },
  {
    "type": "cb_math3",
    "message0": "限制范围(%1, %2, %3)",
    "args0": [
      { "type": "input_value", "name": "VAL", "check": "Number" },
      { "type": "input_value", "name": "MIN", "check": "Number" },
      { "type": "input_value", "name": "MAX", "check": "Number" }
    ],
    "output": "Number", "colour": 230,
    "tooltip": "Math.max(min, Math.min(val, max))"
  },
  {
    "type": "cb_random",
    "message0": "随机小数(0~1)",
    "output": "Number", "colour": 230,
    "tooltip": "Math.random()：0(含)~1(不含)"
  },
  {
    "type": "cb_random_int",
    "message0": "随机整数(%1 ~ %2)",
    "args0": [
      { "type": "input_value", "name": "MIN", "check": "Number" },
      { "type": "input_value", "name": "MAX", "check": "Number" }
    ],
    "output": "Number", "colour": 230,
    "tooltip": "返回 [min, max] 范围内的随机整数"
  },

  // ========== 三元/逻辑增强 ==========
  {
    "type": "cb_ternary",
    "message0": "若 %1 则 %2 否则 %3",
    "args0": [
      { "type": "input_value", "name": "COND", "check": "Boolean" },
      { "type": "input_value", "name": "THEN", "check": null },
      { "type": "input_value", "name": "ELSE", "check": null }
    ],
    "output": null, "outputType": "Number", "colour": 210,
    "tooltip": "条件 ? 真值 : 假值"
  },

  // ========== 字符串 ==========
  {
    "type": "cb_text",
    "message0": "文本 %1",
    "args0": [{ "type": "field_input", "name": "TEXT", "text": "hello" }],
    "output": "String", "colour": 160,
    "tooltip": "字符串常量"
  },
  {
    "type": "cb_str_length",
    "message0": "字符串长度 %1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "String" }],
    "output": "Number", "colour": 160,
    "tooltip": "s.length()"
  },
  {
    "type": "cb_str_concat",
    "message0": "拼接 %1 + %2",
    "args0": [
      { "type": "input_value", "name": "A", "check": "String" },
      { "type": "input_value", "name": "B", "check": "String" }
    ],
    "output": "String", "colour": 160,
    "tooltip": "字符串拼接"
  },
  {
    "type": "cb_str_substring",
    "message0": "截取子串 %1 从第%2位 取%3个字符",
    "args0": [
      { "type": "input_value", "name": "STR", "check": "String" },
      { "type": "input_value", "name": "START", "check": "Number" },
      { "type": "input_value", "name": "LEN", "check": "Number" }
    ],
    "output": "String", "colour": 160,
    "tooltip": "s.substring(start, start+len)"
  },
  {
    "type": "cb_str_indexof",
    "message0": "查找 %1 在 %2 中位置",
    "args0": [
      { "type": "input_value", "name": "NEEDLE", "check": "String" },
      { "type": "input_value", "name": "HAYSTACK", "check": "String" }
    ],
    "output": "Number", "colour": 160,
    "tooltip": "haystack.indexOf(needle)，找不到返回 -1"
  },
  {
    "type": "cb_str_contains",
    "message0": "%1 包含 %2",
    "args0": [
      { "type": "input_value", "name": "HAYSTACK", "check": "String" },
      { "type": "input_value", "name": "NEEDLE", "check": "String" }
    ],
    "output": "Boolean", "colour": 160,
    "tooltip": "haystack.contains(needle)"
  },
  {
    "type": "cb_str_equals",
    "message0": "%1 等于 %2",
    "args0": [
      { "type": "input_value", "name": "A", "check": "String" },
      { "type": "input_value", "name": "B", "check": "String" }
    ],
    "output": "Boolean", "colour": 160,
    "tooltip": "a.equals(b)"
  },
  {
    "type": "cb_str_replace",
    "message0": "替换 %1 中 %2 为 %3",
    "args0": [
      { "type": "input_value", "name": "STR", "check": "String" },
      { "type": "input_value", "name": "OLD", "check": "String" },
      { "type": "input_value", "name": "NEW", "check": "String" }
    ],
    "output": "String", "colour": 160,
    "tooltip": "s.replace(old, new)"
  },
  {
    "type": "cb_str_trim",
    "message0": "去首尾空格 %1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "String" }],
    "output": "String", "colour": 160,
    "tooltip": "s.trim()"
  },
  {
    "type": "cb_str_upper",
    "message0": "转大写 %1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "String" }],
    "output": "String", "colour": 160,
    "tooltip": "s.toUpperCase()"
  },
  {
    "type": "cb_str_lower",
    "message0": "转小写 %1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "String" }],
    "output": "String", "colour": 160,
    "tooltip": "s.toLowerCase()"
  },
  {
    "type": "cb_str_charat",
    "message0": "取第 %2 个字符 of %1",
    "args0": [
      { "type": "input_value", "name": "STR", "check": "String" },
      { "type": "input_value", "name": "INDEX", "check": "Number" }
    ],
    "output": "String", "colour": 160,
    "tooltip": "String.valueOf(s.charAt(index))"
  },
  {
    "type": "cb_num_to_str",
    "message0": "数字转文本 %1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "Number" }],
    "output": "String", "colour": 160,
    "tooltip": "String.valueOf(x)"
  },
  {
    "type": "cb_str_to_num",
    "message0": "文本转数字 %1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "String" }],
    "output": "Number", "colour": 160,
    "tooltip": "Double.parseDouble(s)"
  },

  // ========== 类型转换 ==========
  {
    "type": "cb_cast",
    "message0": "转换为%1 ( %2 )",
    "args0": [
      { "type": "field_dropdown", "name": "TYPE", "options": [
        ["int 整数", "int"], ["long 长整数", "long"],
        ["double 浮点", "double"], ["float 单精度", "float"],
        ["boolean 布尔", "boolean"], ["String 字符串", "String"] ] },
      { "type": "input_value", "name": "VALUE", "check": null }
    ],
    "output": "Number", "colour": 330,
    "tooltip": "(类型)值 — 强制类型转换"
  },

  // ========== 状态 / 计时 ==========
  {
    "type": "cb_state_get",
    "message0": "读取状态 %1",
    "args0": [{ "type": "field_input", "name": "NAME", "text": "t" }],
    "output": "Number", "colour": 290,
    "tooltip": "读取跨 tick 持久化的整数"
  },
  {
    "type": "cb_state_set",
    "message0": "保存状态 %1 = %2",
    "args0": [
      { "type": "field_input", "name": "NAME", "text": "t" },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 290,
    "tooltip": "写入跨 tick 持久化的整数"
  },
  {
    "type": "cb_tick",
    "message0": "当前游戏刻",
    "output": "Number", "colour": 160,
    "tooltip": "onTick 传入的 tick 参数；1 秒=20 刻"
  },
  {
    "type": "cb_seconds",
    "message0": "已运行秒数",
    "output": "Number", "colour": 160,
    "tooltip": "tick / 20 ≈ 已运行的秒数"
  },

  // ========== 自定义过程（函数）==========
  {
    "type": "cb_procedure_def",
    "message0": "定义过程 %1 参数名(可选) %2",
    "args0": [
      { "type": "field_input", "name": "NAME", "text": "我的过程" },
      { "type": "field_input", "name": "PARAM", "text": "x" }
    ],
    "message1": "做 %1",
    "args1": [{ "type": "input_statement", "name": "BODY" }],
    "previousStatement": null, "nextStatement": null, "colour": 350,
    "tooltip": "定义一个可复用的自定义过程（类似函数）。参数名留空 = 无参数。在过程体内用「变量 <参数名>」引用传入的值。"
  },
  {
    "type": "cb_procedure_call",
    "message0": "调用过程 %1 传入 %2",
    "args0": [
      { "type": "field_input", "name": "NAME", "text": "我的过程" },
      { "type": "input_value", "name": "ARG", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 350,
    "tooltip": "调用之前用「定义过程」创建的同名过程，并传入一个数值作为过程参数。"
  },

  // ========== 导入库（扩充到 ~100 个预设）==========
  {
    "type": "cb_import_preset",
    "message0": "导入库 %1",
    "args0": [{ "type": "field_dropdown", "name": "LIB", "options": [
      // ---- java.lang（基础，部分本就可不用import但保留方便）----
      ["java.lang.String 字符串", "java.lang.String"],
      ["java.lang.Math 数学", "java.lang.Math"],
      ["java.lang.System 系统", "java.lang.System"],
      ["java.lang.Class 类反射", "java.lang.Class"],
      ["java.lang.Thread 线程", "java.lang.Thread"],
      ["java.lang.Runtime 运行时", "java.lang.Runtime"],
      ["java.lang.Object 基础对象", "java.lang.Object"],
      ["java.lang.Integer 整数包装", "java.lang.Integer"],
      ["java.lang.Long 长整数包装", "java.lang.Long"],
      ["java.lang.Double 浮点包装", "java.lang.Double"],
      ["java.lang.Boolean 布尔包装", "java.lang.Boolean"],
      ["java.lang.Character 字符包装", "java.lang.Character"],
      ["java.lang.StringBuilder 字串构建", "java.lang.StringBuilder"],
      ["java.lang.StringBuffer 线程安字串", "java.lang.StringBuffer"],
      ["java.lang.Throwable 异常基类", "java.lang.Throwable"],
      ["java.lang.Exception 通用异常", "java.lang.Exception"],
      ["java.lang.Runnable 可运行", "java.lang.Runnable"],
      // ---- java.util（集合/工具）----
      ["java.util.ArrayList 动态数组", "java.util.ArrayList"],
      ["java.util.HashMap 键值表", "java.util.HashMap"],
      ["java.util.HashSet 集合", "java.util.HashSet"],
      ["java.util.LinkedList 链表", "java.util.LinkedList"],
      ["java.util.TreeMap 有序映射", "java.util.TreeMap"],
      ["java.util.TreeSet 有序集合", "java.util.TreeSet"],
      ["java.util.Hashtable 哈希表(线程安)", "java.util.Hashtable"],
      ["java.util.Vector 向量(线程安)", "java.util.Vector"],
      ["java.util.Stack 栈", "java.util.Stack"],
      ["java.util.PriorityQueue 优先队列", "java.util.PriorityQueue"],
      ["java.util.Arrays 数组工具", "java.util.Arrays"],
      ["java.util.Collections 集合工具", "java.util.Collections"],
      ["java.util.Objects 对象工具", "java.util.Objects"],
      ["java.util.Optional 可选值", "java.util.Optional"],
      ["java.util.List 列表接口", "java.util.List"],
      ["java.util.Map 映射接口", "java.util.Map"],
      ["java.util.Set 集合接口", "java.util.Set"],
      ["java.util.Queue 队列接口", "java.util.Queue"],
      ["java.util.Deque 双端队列", "java.util.Deque"],
      ["java.util.Iterator 迭代器", "java.util.Iterator"],
      ["java.util.Comparator 比较器", "java.util.Comparator"],
      ["java.util.Random 随机数", "java.util.Random"],
      ["java.util.Scanner 输入扫描", "java.util.Scanner"],
      ["java.util.UUID 唯一ID", "java.util.UUID"],
      ["java.util.Base64 编解码", "java.util.Base64"],
      ["java.util.Date 日期", "java.util.Date"],
      ["java.util.Timer 定时器", "java.util.Timer"],
      ["java.util.TimeZone 时区", "java.util.TimeZone"],
      ["java.util.Locale 地区", "java.util.Locale"],
      ["java.util.ResourceBundle 资源包", "java.util.ResourceBundle"],
      ["java.util.Properties 属性", "java.util.Properties"],
      ["java.util.BitSet 位集", "java.util.BitSet"],
      ["java.util.Observable 观察者目标", "java.util.Observable"],
      ["java.util.Observer 观察者", "java.util.Observer"],
      // ---- java.util.concurrent（并发）----
      ["java.util.concurrent.TimeUnit 时间单位", "java.util.concurrent.TimeUnit"],
      ["java.util.concurrent.atomic.AtomicInteger 原子整数", "java.util.concurrent.atomic.AtomicInteger"],
      ["java.util.concurrent.atomic.AtomicLong 原子长整数", "java.util.concurrent.atomic.AtomicLong"],
      ["java.util.concurrent.atomic.AtomicBoolean 原子布尔", "java.util.concurrent.atomic.AtomicBoolean"],
      ["java.util.concurrent.CountDownLatch 门闩", "java.util.concurrent.CountDownLatch"],
      ["java.util.concurrent.ExecutorService 线程池", "java.util.concurrent.ExecutorService"],
      ["java.util.concurrent.Executors 线程池工厂", "java.util.concurrent.Executors"],
      ["java.util.concurrent.Future 异步结果", "java.util.concurrent.Future"],
      ["java.util.concurrent.Semaphore 信号量", "java.util.concurrent.Semaphore"],
      // ---- java.io（IO）----
      ["java.io.File 文件", "java.io.File"],
      ["java.io.FileInputStream 文件输入流", "java.io.FileInputStream"],
      ["java.io.FileOutputStream 文件输出流", "java.io.FileOutputStream"],
      ["java.io.BufferedReader 缓冲读", "java.io.BufferedReader"],
      ["java.io.BufferedWriter 缓冲写", "java.io.BufferedWriter"],
      ["java.io.StringReader 字符串读", "java.io.StringReader"],
      ["java.io.StringWriter 字符串写", "java.io.StringWriter"],
      ["java.io.PrintWriter 打印写", "java.io.PrintWriter"],
      ["java.io.InputStream 输入流基类", "java.io.InputStream"],
      ["java.io.OutputStream 输出流基类", "java.io.OutputStream"],
      ["java.io.Reader 读基类", "java.io.Reader"],
      ["java.io.Writer 写基类", "java.io.Writer"],
      ["java.io.IOException IO异常", "java.io.IOException"],
      // ---- java.nio.file（NIO文件）----
      ["java.nio.file.Files 文件工具", "java.nio.file.Files"],
      ["java.nio.file.Paths 路径工具", "java.nio.file.Paths"],
      ["java.nio.file.Path 路径接口", "java.nio.file.Path"],
      ["java.nio.file.StandardOpenOption 打开选项", "java.nio.file.StandardOpenOption"],
      // ---- java.text（格式化）----
      ["java.text.SimpleDateFormat 日期格式", "java.text.SimpleDateFormat"],
      ["java.text.DecimalFormat 数字格式", "java.text.DecimalFormat"],
      ["java.text.MessageFormat 消息格式", "java.text.MessageFormat"],
      // ---- java.time（时间API）----
      ["java.time.LocalDateTime 本地日期时间", "java.time.LocalDateTime"],
      ["java.time.LocalDate 本地日期", "java.time.LocalDate"],
      ["java.time.LocalTime 本地时间", "java.time.LocalTime"],
      ["java.time.Instant 时间戳", "java.time.Instant"],
      ["java.time.Duration 时长", "java.time.Duration"],
      ["java.time.Period 周期", "java.time.Period"],
      ["java.time.format.DateTimeFormatter 时间格式化", "java.time.format.DateTimeFormatter"],
      // ---- java.math（大数）----
      ["java.math.BigInteger 大整数", "java.math.BigInteger"],
      ["java.math.BigDecimal 高精度小数", "java.math.BigDecimal"],
      ["java.MathContext 精度上下文", "java.math.MathContext"],
      // ---- java.net（网络）----
      ["java.net.URL 统一资源定位", "java.net.URL"],
      ["java.net.URI URI标识", "java.net.URI"],
      ["java.net.HttpURLConnection HTTP连接", "java.net.HttpURLConnection"],
      ["java.net.Socket TCP套接字", "java.net.Socket"],
      ["java.net.ServerSocket TCP服务端", "java.net.ServerSocket"],
      // ---- java.security（安全）----
      ["java.security.MessageDigest 摘要算法", "java.security.MessageDigest"],
      ["java.security.SecureRandom 安全随机", "java.security.SecureRandom"],
      // ---- javax.script（脚本）----
      ["javax.script.ScriptEngine 脚本引擎", "javax.script.ScriptEngine"],
      ["javax.script.ScriptEngineManager 引擎管理", "javax.script.ScriptEngineManager"]
    ] }],
    "previousStatement": null, "nextStatement": null, "colour": 60,
    "tooltip": "常用 JDK 库预设；选中后在下方自动出现该库的方法分类"
  },
  {
    "type": "cb_import_custom",
    "message0": "导入库(自定义) %1",
    "args0": [{ "type": "field_input", "name": "LIB", "text": "java.util.Random" }],
    "previousStatement": null, "nextStatement": null, "colour": 60,
    "tooltip": "自己写完整包名/类名"
  },

  // ========== 控制台 / 聊天框 ==========
  {
    "type": "cb_console_msg",
    "message0": "聊天框显示 %1",
    "args0": [{ "type": "input_value", "name": "TEXT", "check": "String" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "聊天框发文字（方圆64格）。颜色代码：§c红 §6金 §b青 §a绿 §e黄 §d粉 §f白 §7灰 §0黑"
  },
  {
    "type": "cb_console_click",
    "message0": "可点击链接 %1 → %2",
    "args0": [
      { "type": "input_value", "name": "TEXT", "check": "String" },
      { "type": "field_input", "name": "URL", "text": "https://" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "聊天框发可点击文字（点文字打开链接，不显示原始 URL）。3秒冷却防刷屏"
  },
  {
    "type": "cb_console_sound",
    "message0": "播放音效 %1",
    "args0": [{ "type": "field_dropdown", "name": "SOUND", "options": [
      ["琴声 note_block.harp", "block.note_block.harp"],
      ["铃声 note_block.bell", "block.note_block.bell"],
      ["电击 beacon.activate", "block.beacon.activate"],
      ["爆炸 generic.explode", "entity.generic.explode"],
      ["升级 player.levelup", "entity.player.levelup"],
      ["点击 ui.button.click", "ui.button.click"],
      ["喇叭 goat.horn.call.0", "goat.horn.call.0"],
      ["铁砧 anvil.use", "block.anvil.use"],
      ["开门 iron_door.open", "block.iron_door.open"],
      ["按钮 button.click", "block.button.click"],
      ["关门 iron_door.close", "block.iron_door.close"],
      ["踩踏 note_block.bass", "block.note_block.bass"],
      ["附魔台 enchant", "block.enchantment_table.use"],
      ["经验球 entity.experience_orb.pickup", "entity.experience_orb.pickup"],
      ["火焰 whoosh", "entity.generic.whoosh"],
      ["物品拾起 item.pickup", "item.pickup"]
    ] }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "播放音效（方圆16格内可听）"
  },
  {
    "type": "cb_console_actionbar",
    "message0": "热力栏显示 %1",
    "args0": [{ "type": "input_value", "name": "TEXT", "check": "String" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "物品栏上方短暂文字（约3秒），支持颜色代码"
  },
  {
    "type": "cb_console_title",
    "message0": "标题栏显示 %1",
    "args0": [{ "type": "input_value", "name": "TEXT", "check": "String" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "屏幕中央显示大标题文字（全屏可见），支持颜色代码"
  },

  // ========== 音频（自定义文件）==========
  {
    "type": "cb_audio_play",
    "message0": "播放音频 %1 音量 %2",
    "args0": [
      { "type": "field_input", "name": "FILE", "text": "ding.mp3" },
      { "type": "input_value", "name": "VOL", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 260,
    "tooltip": "从存档目录 res/media/ 下播放音频文件（mp3/wav/ogg）。音量 0.0~1.0"
  },
  {
    "type": "cb_audio_stop_all",
    "message0": "停止播放所有音频",
    "previousStatement": null, "nextStatement": null, "colour": 260,
    "tooltip": "停止该代码方块当前正在播放的所有自定义音频（playAudio 触发的）"
  },
  {
    "type": "cb_audio_stop_file",
    "message0": "停止播放音频 %1",
    "args0": [
      { "type": "field_input", "name": "FILE", "text": "ding.mp3" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 260,
    "tooltip": "停止该代码方块当前正在播放的指定音频文件（文件名须与 playAudio 一致）"
  },

  // ========== 第二窗口特效（唇色叠加 / 纹理 / 重绘）==========
  {
    "type": "cb_set_lip_color",
    "message0": "设唇色 R%1 G%2 B%3 A%4",
    "args0": [
      { "type": "input_value", "name": "R", "check": "Number" },
      { "type": "input_value", "name": "G", "check": "Number" },
      { "type": "input_value", "name": "B", "check": "Number" },
      { "type": "input_value", "name": "A", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "设置第二原生窗口的唇色叠加层（0~255 整型 RGBA，A=0 关闭叠加）。客户端侧生效，多人服 no-op"
  },
  {
    "type": "cb_clear_lip_color",
    "message0": "清除唇色叠加",
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "清除第二窗口的唇色叠加层（恢复纯纹理/背景渲染）"
  },
  {
    "type": "cb_render_second_window",
    "message0": "请求重绘第二窗口",
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "请求第二原生窗口立即重绘（当前每帧自动驱动，此积木预留作按需重绘入口）"
  },
  {
    "type": "cb_set_second_window_source",
    "message0": "第二窗口显示: %1",
    "args0": [
      { "type": "input_value", "name": "SRC", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "切换第二窗口显示源：'blocks'=方块贴图集 / 'ui'=背包UI元素 / 'screenshot'=主画面（占位）"
  },
  {
    "type": "cb_set_second_window_preset",
    "message0": "第二窗口预设识别: %1",
    "args0": [
      { "type": "input_value", "name": "ON", "check": "Boolean" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "开启/关闭『预设自动识别』：按主窗口当前界面（暂停DFU/背包ESC/死亡/主界面世界）自动切到截图实时抓屏，并把窗口尺寸自动对齐到界面大小。"
  },
  // ========== 可配置第二窗口（多窗口 + 自定义大小/位置/全屏/可关闭）==========
  {
    "type": "cb_create_configurable_window",
    "message0": "定义窗口 编号%1 窗口名%2 宽%3 高%4 x%5 y%6 可关闭%7 可全屏%8 可缩放%9 抢焦点%10",
    "args0": [
      { "type": "input_value", "name": "NUM", "check": null },
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "input_value", "name": "W", "check": "Number" },
      { "type": "input_value", "name": "H", "check": "Number" },
      { "type": "input_value", "name": "X", "check": "Number" },
      { "type": "input_value", "name": "Y", "check": "Number" },
      { "type": "field_dropdown", "name": "CLOSABLE", "options": [["是", "true"], ["否", "false"]] },
      { "type": "field_dropdown", "name": "FULLSCREEN", "options": [["是", "true"], ["否", "false"]] },
      { "type": "field_dropdown", "name": "RESIZABLE", "options": [["是", "true"], ["否", "false"]] },
      { "type": "field_dropdown", "name": "FOCUSABLE", "options": [["前台", "true"], ["后台", "false"]] }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "定义一个可配置的第二原生窗口。编号=内部唯一键（数字/字符串，不显示，去重用：编号相同=同一个窗口，编号不同=新建一个）。窗口名=纯标题栏显示文字（好看而已，不参与创建逻辑，§码会被去掉）。前台=抢焦点（MC 暂停），后台=不抢焦点（MC 继续运行）。可多窗口并存。"
  },
  {
    "type": "cb_resize_configurable_window",
    "message0": "缩放窗口 编号%1 到 宽%2 高%3",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "input_value", "name": "W", "check": "Number" },
      { "type": "input_value", "name": "H", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "按编号改变可配置第二窗口的尺寸（立即生效）。编号=内部唯一键。"
  },
  {
    "type": "cb_toggle_configurable_fullscreen",
    "message0": "切换窗口 编号%1 全屏/窗口化",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "按编号切换可配置第二窗口全屏/窗口化（仅创建时 fullscreenCap=true 才生效）。"
  },
  {
    "type": "cb_set_configurable_window_color",
    "message0": "设窗口 编号%1 背景色 R%2 G%3 B%4 A%5",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "input_value", "name": "R", "check": "Number" },
      { "type": "input_value", "name": "G", "check": "Number" },
      { "type": "input_value", "name": "B", "check": "Number" },
      { "type": "input_value", "name": "A", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "按编号设置可配置第二窗口背景色（0~1 浮点 RGBA，A=0 全透明）。"
  },
  {
    "type": "cb_set_configurable_window_text",
    "message0": "窗口 编号%1 显示文字 %2 大小%3 位置X%4 位置Y%5 颜色%6 %7 %8",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "input_value", "name": "TEXT", "check": "String" },
      { "type": "input_value", "name": "SIZE", "check": "Number" },
      { "type": "input_value", "name": "PX", "check": "Number" },
      { "type": "input_value", "name": "PY", "check": "Number" },
      { "type": "field_dropdown", "name": "COLOR", "options": [
        ["默认(白)", "0xFFFFFFFF"],
        ["白", "0xFFFFFFFF"],
        ["黑", "0xFF000000"],
        ["灰", "0xFFAAAAAA"],
        ["暗灰", "0xFF555555"],
        ["红", "0xFFFF5555"],
        ["暗红", "0xFFAA0000"],
        ["绿", "0xFF55FF55"],
        ["暗绿", "0xFF00AA00"],
        ["青", "0xFF55FFFF"],
        ["暗青", "0xFF00AAAA"],
        ["黄", "0xFFFFFF55"],
        ["橙", "0xFFAA5500"],
        ["蓝", "0xFF5555FF"],
        ["暗蓝", "0xFF0000AA"],
        ["粉", "0xFFFF55FF"],
        ["紫", "0xFFAA00AA"],
        ["自定义", "CUSTOM"]
      ] },
      { "type": "field_input", "name": "CUSTOM_HEX", "text": "FF55AA" },
      { "type": "field_image", "name": "COLOR_SWATCH", "src": "data:image/svg+xml,%3Csvg%20xmlns='http://www.w3.org/2000/svg'%20width='18'%20height='18'%3E%3Crect%20width='18'%20height='18'%20fill='%23FF55AA'%20stroke='%23000'/%3E%3C/svg%3E", "width": 18, "height": 18, "alt": "调色板" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "在窗口内显示文字。位置X/Y=窗口内像素坐标（可为数字/积木/表达式，可做动效 0,0→10,10）；不填或填 -1=跟随对齐（默认左上角，推荐）。注意：不是窗口在屏幕上的位置！越界自动钳到窗口当前大小。超宽自动折行、放不下自动缩小字号，文字始终完整显示。颜色=预设；选『自定义』时右边出现十六进制输入框+调色板按钮，可手输 hex 或点调色板选色。",
    "extensions": ["cb_color_custom_swatch"]
  },
  {
    "type": "cb_set_configurable_window_title",
    "message0": "窗口 编号%1 标题 %2",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "input_value", "name": "TITLE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "按编号修改可配置第二窗口标题栏显示的文字（§ 码会被去掉，纯文本显示在标题栏）。"
  },
  {
    "type": "cb_close_configurable_window",
    "message0": "关闭窗口 编号%1",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "按编号关闭并销毁可配置第二窗口（编号=内部唯一键，和『定义窗口』里的编号对应；窗口名不参与）。与 × 按钮等效，总是允许。"
  },
  {
    "type": "cb_has_configurable_window",
    "message0": "窗口 编号%1 存在?",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "output": "Boolean",
    "tooltip": "按编号查询某可配置第二窗口是否还活着（已关闭/未创建返回 false）。编号=内部唯一键，窗口名不参与。"
  },
  {
    "type": "cb_set_configurable_window_screen",
    "message0": "窗口 编号%1 复刻主画面 %2 每 %3 帧抓一次",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_dropdown", "name": "ON", "options": [["开（实时跟随）", "screen"], ["开（仅3D世界）", "world"], ["开（仅背包界面）", "inventory"], ["开（仅暂停界面）", "pause"], ["HUD特写", "hud"], ["快照（抓一帧定格）", "snapshot"], ["关", ""]] },
      { "type": "input_value", "name": "INTERVAL", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "复刻主窗口画面到该小窗口。\\n【开（实时跟随）】每N帧抓一次，复刻完整主画面（3D世界+HUD+任意界面：暂停菜单/箱子叠什么就复刻什么）。\\n【开（仅3D世界）】只复刻纯3D世界——无血条快捷栏、无暂停菜单/箱子界面；暂停后小窗持续显示静止世界。\\n【开（仅背包界面）】只复刻界面层：主窗口开着背包/箱子/熔炉等容器界面时，小窗实时显示该界面（等比居中黑底）；界面关闭后小窗定格最后一帧画面。\\n【开（仅暂停界面）】只复刻按 ESC 的暂停菜单（开着时实时跟随，关闭后定格）。\\n【HUD特写】只抓 HUD 区域（快捷栏+血条+饥饿+护甲+经验条一带，居中贴底）实时跟随；适合配合主窗口黑屏做\"3D画面一个窗口+HUD特写一个窗口\"的效果。\\n【快照（抓一帧定格）】只抓当前一帧后定格，不再更新。\\n【关】停止镜像，清空画面，恢复纯背景+文字。\\nN=每多少帧抓一次（1=最流畅，10=默认，越大越省；快照模式 N 不生效）。V3.30 起镜像为帧级驱动（每渲染帧），延迟≤1帧。"
  },
  {
    "type": "cb_move_configurable_window",
    "message0": "移动窗口 编号%1 到 X%2 Y%3",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "input_value", "name": "X", "check": "Number" },
      { "type": "input_value", "name": "Y", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "移动窗口到屏幕坐标 (X,Y)。X/Y 可接变量/算式积木（如变量 x），变量每 tick 变化即形成移动轨迹。比『关闭窗口+重建』轻量得多（不重建 GL 上下文/纹理/shader），适合反复改位置的动效。跨线程安全：主线程代做 glfwSetWindowPos。"
  },
  {
    "type": "cb_move_configurable_window_by",
    "message0": "移动窗口 编号%1 偏移 X%2 Y%3",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "input_value", "name": "DX", "check": "Number" },
      { "type": "input_value", "name": "DY", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "按增量移动窗口：当前位置 + (X,Y)。每次调用累加，放进循环/每 tick 调用即可持续移动；X/Y 接变量就得到匀速/加速轨迹。注意：持续累加的变量请用『赋值 x = 变量 x + 2』，不要用『定义 int x = 0』（定义块每 tick 都执行，会把变量重置回 0）。跨线程安全。"
  },
  {
    "type": "cb_scale_configurable_window",
    "message0": "缩放窗口 编号%1 倍率%2 %%",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "input_value", "name": "PCT", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "按百分比缩放窗口（相对当前尺寸）：100=不变，110=放大 10%，90=缩小 10%。每次调用都基于当前尺寸，逐 tick 调用即持续放大/缩小；倍率接变量就是渐进缩放。注意：累加变量用『赋值 x = 变量 x + 1』，不要用『定义 int x = 0』（定义块每 tick 都执行会重置）。结果钳制 32~4096 像素。跨线程安全。"
  },
  {
    "type": "cb_suppress_render",
    "message0": "黑屏 %1 %2 %3",
    "args0": [
      { "type": "field_dropdown", "name": "TARGET", "options": [["主窗口", "MAIN"], ["小窗口", "WIN"]] },
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_dropdown", "name": "ON", "options": [["开", "TRUE"], ["关", "FALSE"]] }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "黑屏开关。选主窗口=整个主窗口黑屏；选小窗口=指定编号的小窗口黑屏（跳过内容渲染，只清背景色）。窗口编号仅在选小窗口时生效。",
    "extensions": ["cb_suppress_id_visibility"]
  },
  {
    "type": "cb_region_mirror",
    "message0": "复刻屏幕区域 编号%1 X%2 Y%3 宽%4 高%5 每%6帧抓一次",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "input_value", "name": "X", "check": "Number" },
      { "type": "input_value", "name": "Y", "check": "Number" },
      { "type": "input_value", "name": "W", "check": "Number" },
      { "type": "input_value", "name": "H", "check": "Number" },
      { "type": "input_value", "name": "INTERVAL", "check": "Number" }
    ],
    "inputsInline": true,
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "复刻主窗口画面中框选的矩形区域到该小窗口（X/Y/宽/高=屏幕像素坐标，左上角为原点，与截图工具一致）。区域裁剪在绘制时完成——循环里逐帧改 X/Y 可做跟踪镜头效果，零额外抓帧成本。N=每多少帧抓一次（1=最流畅，10=默认）。配合『区域效果』积木可旋转/镜像。"
  },
  {
    "type": "cb_region_effect",
    "message0": "区域效果 编号%1 旋转%2 角度%3 镜像%4",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_dropdown", "name": "ROT", "options": [["0°", "0"], ["90°", "1"], ["180°", "2"], ["270°", "3"], ["手动角度", "MANUAL"]] },
      { "type": "input_value", "name": "DEG", "check": "Number" },
      { "type": "field_dropdown", "name": "MIRROR", "options": [["无", "0"], ["左右", "1"], ["上下", "2"]] }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "设置『复刻屏幕区域』窗口的显示效果：旋转（预设 0/90/180/270 度，或选手动角度填任意度数，顺时针）+ 镜像（左右翻转/上下翻转）。任意角度为顶点旋转实现，零渲染开销；旋转后越界自动等比缩小适配窗口；两者可叠加。",
    "extensions": ["cb_region_deg_visibility"]
  },
  {
    "type": "cb_window_effect",
    "message0": "窗口效果 编号%1 效果%2 数值%3",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_dropdown", "name": "EFFECT", "options": [
        ["缩放 %", "SCALE"], ["旋转 90°", "ROT90"], ["旋转 180°", "ROT180"], ["旋转 270°", "ROT270"],
        ["旋转 手动角度", "ROT_MANUAL"], ["镜像 左右", "MIRROR_H"], ["镜像 上下", "MIRROR_V"],
        ["镜像 关", "MIRROR_OFF"], ["重置效果", "RESET"]
      ] },
      { "type": "input_value", "name": "VAL", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "统一设置小窗口显示效果：缩放（百分比，100=不变，110=放大10%，90=缩小10%，持续调用渐变缩放）／旋转（90/180/270 预设，或手动角度任意度数，顺时针，越界自动等比缩小）／镜像（左右、上下翻转或关闭）／重置（清除全部效果）。注：选镜像或旋转预设时数值框无效自动隐藏；镜像与旋转互相重置（每次调用设单一效果维度），需叠加用「区域效果」积木。",
    "extensions": ["cb_effect_val_visibility"]
  },
  {
    "type": "cb_custom_screen_mirror",
    "message0": "复刻界面 编号%1 名为%2 每%3帧抓一次",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_input", "name": "NAME", "text": "SignEditScreen" },
      { "type": "input_value", "name": "INTERVAL", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "复刻任意打开的界面到该小窗口。填界面类名（忽略大小写，Screen 后缀可省略），如：SignEditScreen（告示牌编辑）、CraftingScreen（工作台）、ChatScreen（聊天栏）、BookEditScreen（成书编辑）。打开匹配界面时小窗实时显示（等比黑底居中），关闭后定格最后一帧（同背包/暂停界面复制行为）。"
  },
  {
    "type": "cb_region_warp",
    "message0": "区域扭曲 编号%1 四角坐标%2",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_input", "name": "WARP", "text": "" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "四角扭曲：把『复刻屏幕区域』的画面扭成任意四边形（与框选工具栏「扭曲」效果一致）。格式：左上X,左上Y,右上X,右上Y,右下X,右下Y,左下X,左下Y（屏幕像素，逗号分隔8个数）。填空=清除扭曲恢复矩形。推荐用顶栏「🔲 框选区域」拖出来自动回填，不必手填。"
  },
  {
    "type": "cb_window_taskbar_group",
    "message0": "任务栏分组 编号%1 组名%2 图标%3",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_input", "name": "GROUP", "text": "监视" },
      { "type": "field_input", "name": "ICON", "text": "" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "把小窗口变成独立应用：在 Windows 任务栏上单独占一个图标，不再和 MC 主窗口堆在一个图标里。\n【组名】相同的窗口自动堆叠成同一个图标（分类）；填空=恢复默认（回到和 MC 主窗口堆一起）。组名可以用中文（如：监视/地图/仪表盘）。\n【图标】默认用 CodeBlock Mod 的 LOGO。可填相对路径（存档 res/icons/ 目录下，如 map.png，与 program/media 同级）或绝对路径（如 C:\\icons\\map.png）；找不到时回退默认 LOGO。\n右键积木 → 「从文件选择图标」可直接点选 res/icons/ 里的图片。图标可重复设置，改了立即生效。",
    "extensions": ["cb_taskbar_icon_menu"]
  },
  {
    "type": "cb_region_lasso",
    "message0": "区域套索 编号%1 顶点坐标%2",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_input", "name": "LASSO", "text": "" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "自由圈选：只显示被圈起来的画面，圈外=窗口背景色（配合\u300c窗口背景色\u300d积木可做出异形窗口效果）。格式：x1,y1,x2,y2,...（屏幕像素，≥3 个点的闭合多边形）。填空=清除恢复矩形。推荐用顶栏「🔲框选区域」→「自由圈选」拖出来自动回填，不必手填。与「区域扭曲」互斥。"
  },
  {
    "type": "cb_window_picture",
    "message0": "%{BKY_I18N_BLK_PICTURE}",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_input", "name": "FILE", "text": "logo.png" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "%{BKY_I18N_TT_PICTURE}"
  },
  {
    "type": "cb_window_video",
    "message0": "%{BKY_I18N_BLK_VIDEO}",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_input", "name": "FILE", "text": "intro.mp4" },
      { "type": "field_dropdown", "name": "LOOP", "options": [[I18N.get() === "en" ? "ON (loop)" : I18N.get() === "zh" ? "开（循环）" : "ON", "TRUE"], [I18N.get() === "en" ? "OFF (freeze)" : I18N.get() === "zh" ? "关（播完定格）" : "OFF", "FALSE"]] }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "%{BKY_I18N_TT_VIDEO}"
  },
  {
    "type": "cb_get_f3_text",
    "message0": "获取F3文字",
    "output": "String",
    "colour": 330,
    "tooltip": "获取当前 F3 调试文本（左列+右列合并，\\n换行）。F3 未开返回空字符串。配合『窗口显示文字』积木使用。"
  },
  {
    "type": "cb_window_show_f3",
    "message0": "窗口 编号%1 显示F3文字 %2",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null },
      { "type": "field_dropdown", "name": "ON", "options": [["开", "TRUE"], ["关", "FALSE"]] }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "把当前 F3 调试文字显示到指定小窗口。开启时：字号自动跟窗口大小缩放（窗口越大字越大），且主窗口的 F3 文字自动隐藏（F3 完整迁移到小窗口）；关闭时：恢复主窗口 F3 显示并清空小窗口文字。F3 未开时窗口显示空。"
  },
  {
    "type": "cb_clear_configurable_window",
    "message0": "清屏（清空显示内容） 编号%1",
    "args0": [
      { "type": "input_value", "name": "ID", "check": null }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "清空窗口里显示的所有内容（文字+主画面镜像全部清掉，恢复纯背景色），窗口本身不关闭。区别于『关闭窗口』=销毁窗口。"
  },
  // ========== 命令（命令方块式）==========
  {
    "type": "cb_command",
    "message0": "执行命令 %1",
    "args0": [{ "type": "input_value", "name": "CMD", "check": "String" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "执行一条 Minecraft 命令（命令方块权限等级 2，位置=方块中心）。如：say Hello、give @s diamond 1"
  },

  // ========== 命令积木（图形化 → 命令字符串）==========
  // ===== 目标选择器（公共下拉，@s/@a/@e/@p/@r） =====
  // ===== 物品下拉（give） =====
  // ===== 实体下拉（summon） =====
  // ===== 效果下拉（effect） =====
  // ===== 方块下拉（setblock/fill） =====
  { "type": "cb_cmd_give", "message0": "给予 %1 物品 %2 数量 %3",
    "args0": [
      { "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET },
      { "type": "field_dropdown", "name": "ITEM", "options": CMD_ITEMS },
      { "type": "field_input", "name": "COUNT", "text": "1" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/give <目标> <物品> <数量>" },
  { "type": "cb_cmd_tp", "message0": "传送 %1 到 %2 %3 %4",
    "args0": [
      { "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET },
      { "type": "field_input", "name": "X", "text": "~" },
      { "type": "field_input", "name": "Y", "text": "~" },
      { "type": "field_input", "name": "Z", "text": "~" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/tp <目标> <x> <y> <z>（~ 相对、^ 局部）" },
  { "type": "cb_cmd_say", "message0": "说 %1",
    "args0": [{ "type": "field_input", "name": "MSG", "text": "Hello" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/say <消息>" },
  { "type": "cb_cmd_summon", "message0": "召唤 %1 于 %2 %3 %4",
    "args0": [
      { "type": "field_dropdown", "name": "ENTITY", "options": CMD_ENTITIES },
      { "type": "field_input", "name": "X", "text": "~" },
      { "type": "field_input", "name": "Y", "text": "~" },
      { "type": "field_input", "name": "Z", "text": "~" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/summon <实体> <x> <y> <z>" },
  { "type": "cb_cmd_effect", "message0": "效果 给予 %1 %2 持续 %3 秒 等级 %4",
    "args0": [
      { "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET },
      { "type": "field_dropdown", "name": "EFFECT", "options": CMD_EFFECTS },
      { "type": "field_input", "name": "DURATION", "text": "30" },
      { "type": "field_input", "name": "AMP", "text": "0" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/effect give <目标> <效果> <秒> <等级>" },
  { "type": "cb_cmd_setblock", "message0": "放方块 %1 于 %2 %3 %4",
    "args0": [
      { "type": "field_dropdown", "name": "BLOCK", "options": CMD_BLOCKS },
      { "type": "field_input", "name": "X", "text": "~" },
      { "type": "field_input", "name": "Y", "text": "~" },
      { "type": "field_input", "name": "Z", "text": "~" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/setblock <x> <y> <z> <方块>" },
  { "type": "cb_cmd_fill", "message0": "填充 %1 %2 %3 到 %4 %5 %6 用 %7",
    "args0": [
      { "type": "field_input", "name": "X1", "text": "0" },
      { "type": "field_input", "name": "Y1", "text": "0" },
      { "type": "field_input", "name": "Z1", "text": "0" },
      { "type": "field_input", "name": "X2", "text": "5" },
      { "type": "field_input", "name": "Y2", "text": "0" },
      { "type": "field_input", "name": "Z2", "text": "5" },
      { "type": "field_dropdown", "name": "BLOCK", "options": CMD_BLOCKS }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/fill <x1> <y1> <z1> <x2> <y2> <z2> <方块>" },
  { "type": "cb_cmd_kill", "message0": "击杀 %1",
    "args0": [{ "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/kill <目标>" },
  { "type": "cb_cmd_gamemode", "message0": "游戏模式 %1 %2",
    "args0": [
      { "type": "field_dropdown", "name": "MODE", "options": [
        ["生存", "survival"], ["创造", "creative"], ["冒险", "adventure"], ["旁观", "spectator"]
      ]},
      { "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/gamemode <模式> <目标>" },
  { "type": "cb_cmd_time", "message0": "时间设为 %1",
    "args0": [{ "type": "field_dropdown", "name": "TIME", "options": [
      ["白天", "day"], ["中午", "noon"], ["夜晚", "night"], ["午夜", "midnight"], ["日出", "0"], ["日落", "13000"]
    ]}],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/time set <值>" },
  { "type": "cb_cmd_weather", "message0": "天气 %1",
    "args0": [{ "type": "field_dropdown", "name": "WEATHER", "options": [
      ["晴朗", "clear"], ["下雨", "rain"], ["雷暴", "thunder"]
    ]}],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/weather <类型>" },
  { "type": "cb_cmd_title", "message0": "标题 %1 显示 %2",
    "args0": [
      { "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET },
      { "type": "field_input", "name": "MSG", "text": "Hello World" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/title <目标> title <JSON文本>" },
  { "type": "cb_cmd_raw", "message0": "原始命令 %1",
    "args0": [{ "type": "field_input", "name": "CMD", "text": "say Hello" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "直接输入完整命令文本" }
]);

// ===== 多窗口编排积木（编辑态）→ 导出 *.timeline.json（运行时）=====
// 这些积木不生成 Java，由下面的 buildTimeline() 直接组装 JSON。
Blockly.common.defineBlocksWithJsonArray([
  { "type": "cb_orch_root", "message0": "编排 音频 %1 画布 %2 帧率 %3",
    "args0": [
      { "type": "field_input", "name": "AUDIO", "text": "music.mp3" },
      { "type": "field_dropdown", "name": "CANVAS", "options": [["1920×1080", "1920x1080"], ["1280×720", "1280x720"]] },
      { "type": "field_number", "name": "FPS", "value": 30, "min": 1, "max": 120 }],
    "message1": "窗口定义 %1",
    "args1": [{ "type": "input_statement", "name": "WINS" }],
    "message2": "时间轴 %1",
    "args2": [{ "type": "input_statement", "name": "CUES" }],
    "colour": 30, "tooltip": "编排入口：音频、设计画布、帧率" },
  { "type": "cb_orch_window", "message0": "窗口 %1 标题 %2 宽 %3 高 %4 X %5 %6 Y %7 %8 可关闭 %9",
    "args0": [
      { "type": "field_input", "name": "ID", "text": "win1" },
      { "type": "field_input", "name": "TITLE", "text": "窗口1" },
      { "type": "field_number", "name": "W", "value": 450, "min": 32 },
      { "type": "field_number", "name": "H", "value": 300, "min": 32 },
      { "type": "field_dropdown", "name": "XMODE", "options": [["居中", "mid"], ["距左", "gapL"], ["距右", "gapR"], ["坐标", "abs"]] },
      { "type": "field_number", "name": "XVAL", "value": 0 },
      { "type": "field_dropdown", "name": "YMODE", "options": [["居中", "mid"], ["距上", "gapT"], ["距下", "gapB"], ["坐标", "abs"]] },
      { "type": "field_number", "name": "YVAL", "value": 0 },
      { "type": "field_checkbox", "name": "CLOSABLE", "checked": true }],
    "previousStatement": null, "nextStatement": null, "colour": 30,
    "tooltip": "定义一个编排窗口（设计稿坐标，运行时按屏幕等比缩放）" },
  { "type": "cb_orch_at", "message0": "在 %1 毫秒",
    "args0": [{ "type": "field_number", "name": "T", "value": 0, "min": 0 }],
    "message1": "执行 %1",
    "args1": [{ "type": "input_statement", "name": "DO" }],
    "previousStatement": null, "nextStatement": null, "colour": 30,
    "tooltip": "时间轴节点：到点执行一串动作" },
  { "type": "cb_orch_show", "message0": "显示窗口 %1 过渡 %2",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_dropdown", "name": "TRANS", "options": [["默认", "default"], ["淡入", "fade"], ["无", "none"]] }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "显示窗口（默认 120ms 淡入+缩放）" },
  { "type": "cb_orch_hide", "message0": "隐藏窗口 %1 过渡 %2",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_dropdown", "name": "TRANS", "options": [["默认", "default"], ["淡出", "fade"], ["无", "none"]] }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "隐藏窗口（默认 100ms 淡出）" },
  { "type": "cb_orch_move", "message0": "移动窗口 %1 到 X %2 %3 Y %4 %5 时长 %6 ms 缓动 %7",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_dropdown", "name": "XMODE", "options": [["居中", "mid"], ["距左", "gapL"], ["距右", "gapR"], ["坐标", "abs"]] },
      { "type": "field_number", "name": "XVAL", "value": 0 },
      { "type": "field_dropdown", "name": "YMODE", "options": [["居中", "mid"], ["距上", "gapT"], ["距下", "gapB"], ["坐标", "abs"]] },
      { "type": "field_number", "name": "YVAL", "value": 0 },
      { "type": "field_number", "name": "DUR", "value": 200, "min": 0 },
      { "type": "field_dropdown", "name": "EASE", "options": [["outCubic", "outCubic"], ["outQuad", "outQuad"], ["linear", "linear"], ["inCubic", "inCubic"]] }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "按缓动移动窗口" },
  { "type": "cb_orch_resize", "message0": "缩放窗口 %1 到 %2 × %3 锚点 %4 时长 %5 ms",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_number", "name": "W2", "value": 450, "min": 32 },
      { "type": "field_number", "name": "H2", "value": 300, "min": 32 },
      { "type": "field_dropdown", "name": "ANCHOR", "options": [["中心", "center"], ["左上", "leftTop"]] },
      { "type": "field_number", "name": "DUR", "value": 200, "min": 0 }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "缩放窗口（可选中心锚点）" },
  { "type": "cb_orch_seq", "message0": "窗口 %1 序列帧 %2 帧率 %3 步进 %4 循环 %5",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_input", "name": "DIR", "text": "seq1" },
      { "type": "field_number", "name": "FPS", "value": 30, "min": 1 },
      { "type": "field_number", "name": "STEP", "value": 1, "min": 1 },
      { "type": "field_checkbox", "name": "LOOP", "checked": true }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "播放 res/sequences/<目录> 的序列帧" },
  { "type": "cb_orch_keyframe", "message0": "窗口 %1 关键帧 %2 循环 %3",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_input", "name": "DIR", "text": "seq1" },
      { "type": "field_checkbox", "name": "LOOP", "checked": false }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "按 metadata.json 关键帧表播放" },
  { "type": "cb_orch_seq_stop", "message0": "窗口 %1 停止序列帧",
    "args0": [{ "type": "field_input", "name": "W", "text": "win1" }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "停止序列帧" },
  { "type": "cb_orch_picture", "message0": "窗口 %1 显示图片 %2",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_input", "name": "FILE", "text": "photo.png" }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "显示 res/pictures/<文件>（120ms 交叉淡化）" },
  { "type": "cb_orch_video", "message0": "窗口 %1 播放视频 %2 循环 %3",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_input", "name": "FILE", "text": "clip.mp4" },
      { "type": "field_checkbox", "name": "LOOP", "checked": true }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "播放 res/videos/<文件>（mp4/H.264）" },
  { "type": "cb_orch_text", "message0": "窗口 %1 文字 %2 字号 %3 颜色 %4 对齐 %5 字距 %6 X %7 Y %8",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_input", "name": "TEXT", "text": "文字" },
      { "type": "field_number", "name": "SIZE", "value": 64, "min": 8 },
      { "type": "field_input", "name": "COLOR", "text": "#474747" },
      { "type": "field_dropdown", "name": "ALIGN", "options": [["左", "left"], ["中", "center"], ["右", "right"]] },
      { "type": "field_number", "name": "SPACING", "value": 0 },
      { "type": "field_number", "name": "X", "value": 0 },
      { "type": "field_number", "name": "Y", "value": 0 }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "整段文字（支持 \\n 换行）" },
  { "type": "cb_orch_rich", "message0": "窗口 %1 混排 %2 对齐 %3 X %4 Y %5 字距 %6",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_input", "name": "RICH", "text": "560:え|200:？" },
      { "type": "field_dropdown", "name": "ALIGN", "options": [["左", "left"], ["中", "center"], ["右", "right"]] },
      { "type": "field_number", "name": "X", "value": 0 },
      { "type": "field_number", "name": "Y", "value": 0 },
      { "type": "field_number", "name": "SPACING", "value": 0 }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "混排字号：每段写成 字号:文字，用 | 分隔" },
  { "type": "cb_orch_deco", "message0": "窗口 %1 装饰 %2 位置 %3 %4 大小 %5 旋转 %6 抖动 %7",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_dropdown", "name": "SHAPE", "options": [["圆", "circle"], ["三角", "triangle"], ["方", "square"], ["线", "line"]] },
      { "type": "field_number", "name": "X", "value": 0 },
      { "type": "field_number", "name": "Y", "value": 0 },
      { "type": "field_number", "name": "SIZE", "value": 100, "min": 1 },
      { "type": "field_number", "name": "ROT", "value": 0 },
      { "type": "field_number", "name": "JITTER", "value": 0, "min": 0 }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "装饰图形（会替换该窗口现有装饰）" },
  { "type": "cb_orch_bg", "message0": "窗口 %1 背景 %2",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_input", "name": "COLOR", "text": "#FFFFFF" }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "背景色 #RRGGBB / #AARRGGBB" },
  { "type": "cb_orch_preload", "message0": "窗口 %1 预载序列帧 %2 帧率 %3 步进 %4",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_input", "name": "DIR", "text": "seq1" },
      { "type": "field_number", "name": "FPS", "value": 30, "min": 1 },
      { "type": "field_number", "name": "STEP", "value": 1, "min": 1 }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "提前解码前几帧，减少首次显示卡顿" },
  { "type": "cb_orch_unload", "message0": "窗口 %1 卸载序列帧 %2",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_input", "name": "DIR", "text": "seq1" }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "释放该窗口的序列缓存" },
  { "type": "cb_orch_shake", "message0": "窗口 %1 抖动 %2 幅度 %3 间隔 %4 ms",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_dropdown", "name": "ON", "options": [["开", "true"], ["关", "false"]] },
      { "type": "field_number", "name": "AMP", "value": 1, "min": 0 },
      { "type": "field_number", "name": "INTERVAL", "value": 33, "min": 16 }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "窗口随机抖动" },
  { "type": "cb_orch_rotate", "message0": "窗口 %1 旋转 %2 度/秒",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_number", "name": "DEG", "value": 16.875 }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "图片/序列帧持续旋转（0=停）" },
  { "type": "cb_orch_raise", "message0": "窗口 %1 置顶",
    "args0": [{ "type": "field_input", "name": "W", "text": "win1" }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "提到同层最前" },
  { "type": "cb_orch_zoom", "message0": "窗口 %1 图片 %2 目标 %3 × %4 放大 %5 ms 淡入 %6 ms 停留后淡出 %7 ms",
    "args0": [
      { "type": "field_input", "name": "W", "text": "win1" },
      { "type": "field_input", "name": "FILE", "text": "photo.png" },
      { "type": "field_number", "name": "W2", "value": 553, "min": 32 },
      { "type": "field_number", "name": "H2", "value": 500, "min": 32 },
      { "type": "field_number", "name": "ZOOM", "value": 4000, "min": 0 },
      { "type": "field_number", "name": "FADEIN", "value": 1000, "min": 0 },
      { "type": "field_number", "name": "OUT", "value": 2000, "min": 0 }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "图片从中心 1/4 放大入场，停留后自动淡出" },
  { "type": "cb_orch_close", "message0": "关闭窗口 %1",
    "args0": [{ "type": "field_input", "name": "W", "text": "win1" }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "关闭并销毁窗口" },
  { "type": "cb_orch_audio", "message0": "播放音频 %1 音量 %2",
    "args0": [
      { "type": "field_input", "name": "FILE", "text": "music.mp3" },
      { "type": "field_number", "name": "VOL", "value": 1.0, "min": 0, "max": 1, "precision": 0.1 }],
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "以该音频作为时间轴时钟" },
  { "type": "cb_orch_audio_stop", "message0": "停止音频",
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "停止编排音频" },
  { "type": "cb_play_orchestration", "message0": "播放编排文件 %1",
    "args0": [{ "type": "field_input", "name": "FILE", "text": "demo.timeline.json" }],
    "previousStatement": null, "nextStatement": null, "colour": 30,
    "tooltip": "加载 res/program/<文件> 并开始多窗口编排" },
  { "type": "cb_stop_orchestration", "message0": "停止编排",
    "previousStatement": null, "nextStatement": null, "colour": 30, "tooltip": "停止当前编排并关闭它创建的窗口" }
]);

// ===== 命令积木映射（EZCommand-blockly 的积木 → 原生命令）=====
// 只做一层映射：积木攒出命令文本，交给 ctx.executeCommand 走既有执行路径。
var EZ_EFFECTS = [
  ["速度提升", "speed"], ["缓慢", "slowness"], ["急迫", "haste"], ["挖掘疲劳", "mining_fatigue"],
  ["力量", "strength"], ["瞬间治疗", "instant_health"], ["瞬间伤害", "instant_damage"],
  ["跳跃提升", "jump_boost"], ["反胃", "nausea"], ["生命恢复", "regeneration"],
  ["抗性提升", "resistance"], ["抗火", "fire_resistance"], ["水下呼吸", "water_breathing"],
  ["隐身", "invisibility"], ["失明", "blindness"], ["夜视", "night_vision"],
  ["饥饿", "hunger"], ["虚弱", "weakness"], ["中毒", "poison"], ["凋零", "wither"],
  ["生命提升", "health_boost"], ["伤害吸收", "absorption"], ["饱和", "saturation"],
  ["发光", "glowing"], ["漂浮", "levitation"], ["幸运", "luck"], ["霉运", "unluck"],
  ["缓降", "slow_falling"], ["潮涌能量", "conduit_power"], ["海豚的恩惠", "dolphins_grace"],
  ["不祥之兆", "bad_omen"], ["村庄英雄", "hero_of_the_village"], ["黑暗", "darkness"]
];

Blockly.common.defineBlocksWithJsonArray([
  { "type": "ez_type_player", "message0": "玩家 %1",
    "args0": [{ "type": "field_input", "name": "NAME", "text": "Player" }],
    "output": "String", "colour": 240, "tooltip": "玩家名（写 @p 也行）" },
  { "type": "ez_type_uuid", "message0": "UUID %1",
    "args0": [{ "type": "field_input", "name": "UUID", "text": "12345678-1234-1234-1234-123456789012" }],
    "output": "String", "colour": 240, "tooltip": "指定 UUID 的实体" },
  { "type": "ez_type_selector", "message0": "目标 %1",
    "args0": [{ "type": "field_dropdown", "name": "SEL", "options": [
      ["最近玩家", "@p"], ["随机玩家", "@r"], ["所有实体", "@e"], ["所有玩家", "@a"], ["自己", "@s"]
    ]}],
    "output": "String", "colour": 240, "mutator": "ez_selector_mutator", "tooltip": "实体选择器（齿轮可加距离/名字条件）" },
  { "type": "ez_type_selector_adv", "message0": "目标 %1 距离 %2 名字 %3",
    "args0": [
      { "type": "field_dropdown", "name": "SEL", "options": [
        ["最近玩家", "p"], ["随机玩家", "r"], ["所有实体", "e"], ["所有玩家", "a"], ["自己", "s"]
      ]},
      { "type": "field_input", "name": "DIST", "text": "" },
      { "type": "field_input", "name": "NAME", "text": "" }
    ],
    "output": "String", "colour": 240,
    "tooltip": "带条件的实体选择器：距离可写 5 或 3..10，名字留空表示不限" },
  { "type": "ez_type_pos", "message0": "坐标 x %1 y %2 z %3",
    "args0": [
      { "type": "field_input", "name": "X", "text": "0" },
      { "type": "field_input", "name": "Y", "text": "4" },
      { "type": "field_input", "name": "Z", "text": "0" }
    ],
    "output": "String", "colour": 230, "tooltip": "绝对坐标（可用 ~ 相对坐标）" },
  { "type": "ez_type_text", "message0": "文本 %1",
    "args0": [{ "type": "field_input", "name": "TEXT", "text": "Hello" }],
    "output": "String", "colour": 160, "tooltip": "任意文本参数（玩家名、消息、NBT 等）" },
  { "type": "ez_type_number", "message0": "数值 %1",
    "args0": [{ "type": "field_input", "name": "NUM", "text": "1" }],
    "output": "String", "colour": 230, "tooltip": "数值参数（可写 1、30、3.5 或 ~）" },
  { "type": "ez_entity_effect", "message0": "✨ 对 %1 施加 %2 等级 %3 持续 %4 秒 粒子 %5",
    "args0": [
      { "type": "input_value", "name": "TARGET", "check": "String" },
      { "type": "field_dropdown", "name": "EFFECT", "options": EZ_EFFECTS },
      { "type": "field_input", "name": "AMPLIFIER", "text": "1" },
      { "type": "field_input", "name": "SECONDS", "text": "30" },
      { "type": "field_checkbox", "name": "PARTICLE", "checked": true }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 230,
    "tooltip": "/effect <目标> minecraft:<效果> <秒> <等级>" },
  { "type": "ez_world_weather", "message0": "天气设为 %1",
    "args0": [{ "type": "field_dropdown", "name": "WEATHER", "options": [
      ["☀️ 晴", "clear"], ["🌧️ 雨", "rain"], ["⛈️ 雷雨", "thunder"]
    ]}],
    "previousStatement": null, "nextStatement": null, "colour": 230,
    "tooltip": "/weather clear|rain|thunder" },
  { "type": "ez_world_tp_entity", "message0": "%1 传送到 %2",
    "args0": [
      { "type": "input_value", "name": "FROM", "check": "String" },
      { "type": "input_value", "name": "TO", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 230,
    "tooltip": "/tp <来源> <目标>" },
  { "type": "ez_world_tp_pos", "message0": "%1 传送到坐标 %2",
    "args0": [
      { "type": "input_value", "name": "FROM", "check": "String" },
      { "type": "input_value", "name": "TO", "check": "String" }
    ],
    "inputsInline": true,
    "previousStatement": null, "nextStatement": null, "colour": 230, "mutator": "ez_tp_mutator",
    "tooltip": "/tp <来源> <x> <y> <z>（齿轮可设置朝向）" },
  { "type": "ez_world_tp_pos_facing", "message0": "%1 传送到 %2 朝向 %3 %4",
    "args0": [
      { "type": "input_value", "name": "FROM", "check": "String" },
      { "type": "input_value", "name": "TO", "check": "String" },
      { "type": "field_dropdown", "name": "FACE", "options": [
        ["保持原方向", "KEEP"], ["指定角度", "ANGLES"], ["指定坐标", "POS"], ["指定实体", "ENTITY"]
      ]},
      { "type": "field_input", "name": "FP", "text": "0 0" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 230,
    "tooltip": "带朝向的传送：角度写 0 0，坐标写 0 4 0，实体写 @p" },
  { "type": "ez_server_ban", "message0": "封禁玩家 %1",
    "args0": [{ "type": "input_value", "name": "PLAYER", "check": "String" }],
    "previousStatement": null, "nextStatement": null, "colour": 345,
    "tooltip": "/ban <玩家>" },
  { "type": "ez_server_pardon", "message0": "解除封禁 %1",
    "args0": [{ "type": "input_value", "name": "PLAYER", "check": "String" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "/pardon <玩家>" },
  { "type": "ez_event_onfunction", "message0": "当函数 %1 执行时",
    "args0": [{ "type": "field_input", "name": "NAME", "text": "test:test" }],
    "previousStatement": null, "nextStatement": null, "colour": 60,
    "tooltip": "函数执行时运行下方命令（映射自 EZCommand 事件积木）" },
  { "type": "ez_type_selector_nomutator", "message0": "目标 %1",
    "args0": [{ "type": "field_dropdown", "name": "SEL", "options": [
      ["最近玩家", "p"], ["随机玩家", "r"], ["所有实体", "e"], ["所有玩家", "a"], ["自己", "s"]
    ]}],
    "output": "String", "colour": 240, "tooltip": "基础实体选择器（不带齿轮）" },
  { "type": "ez_type_player_mode", "message0": "模式 %1",
    "args0": [{ "type": "field_dropdown", "name": "MODE", "options": [
      ["玩家名", "nickname"], ["选择器", "selector"], ["UUID", "uuid"]
    ]}],
    "nextStatement": "selector", "colour": 240,
    "tooltip": "选择目标模式并连接对应类型块" },
  { "type": "ez_selector_root", "message0": "选择器条件 %1",
    "args0": [{ "type": "input_statement", "name": "OPTIONS" }],
    "colour": 230, "tooltip": "选择器条件容器（齿轮内部使用）" },
  { "type": "ez_selector_distance", "message0": "距离 %1",
    "args0": [{ "type": "field_checkbox", "name": "RANGE", "checked": false }],
    "previousStatement": "selector", "nextStatement": "selector", "colour": 230,
    "tooltip": "距离条件（齿轮内部使用）" },
  { "type": "ez_selector_name", "message0": "名字",
    "previousStatement": "selector", "nextStatement": "selector", "colour": 230,
    "tooltip": "名字条件（齿轮内部使用）" },
  { "type": "ez_tp_direction", "message0": "朝向 %1",
    "args0": [{ "type": "field_dropdown", "name": "DIRECTION", "options": [
      ["保持原方向", "KEEP_ORIGINAL"], ["指定角度", "DEFINE_FACING"],
      ["指定坐标", "DEFINE_POS"], ["指定实体", "DEFINE_ENTITY"]
    ]}],
    "colour": 230, "tooltip": "传送朝向（齿轮内部使用）" }
]);

// ===== 齿轮（mutator）移植自 EZCommand-blockly：选择器条件 / 传送朝向 =====
Blockly.Extensions.registerMutator("ez_selector_mutator", {
  useDistance: false, useDistanceRange: false, useName: false,
  mutationToDom: function () {
    var c = Blockly.utils.xml.createElement("mutation");
    c.setAttribute("useDistance", this.useDistance);
    if (this.useDistance) c.setAttribute("useDistanceRange", this.useDistanceRange);
    c.setAttribute("useName", this.useName);
    return c;
  },
  domToMutation: function (xml) {
    this.useDistance = xml.getAttribute("useDistance") == "true";
    if (this.useDistance) this.useDistanceRange = xml.getAttribute("useDistanceRange") == "true";
    else this.useDistanceRange = false;
    this.useName = xml.getAttribute("useName") == "true";
    this.updateShape();
  },
  saveExtraState: function () {
    var s = Object.create(null);
    s.useDistance = this.useDistance;
    if (this.useDistance) s.useDistanceRange = this.useDistanceRange;
    s.useName = this.useName;
    return s;
  },
  loadExtraState: function (s) {
    this.useDistance = s.useDistance;
    if (this.useDistance) this.useDistanceRange = s.useDistanceRange;
    else this.useDistanceRange = false;
    this.useName = s.useName;
    this.updateShape();
  },
  decompose: function (workspace) {
    var root = workspace.newBlock("ez_selector_root");
    root.initSvg();
    var conn = root.getInput("OPTIONS").connection;
    if (this.useDistance) {
      var d = workspace.newBlock("ez_selector_distance");
      d.initSvg();
      if (this.useDistanceRange) d.setFieldValue("TRUE", "RANGE");
      conn.connect(d.previousConnection);
      conn = d.nextConnection;
    }
    if (this.useName) {
      var n = workspace.newBlock("ez_selector_name");
      n.initSvg();
      conn.connect(n.previousConnection);
    }
    return root;
  },
  compose: function (root) {
    this.useDistance = this.useDistanceRange = this.useName = false;
    var list = root.getDescendants(true);
    for (var i = 1; i < list.length; i++) {
      var o = list[i];
      if (o.type === "ez_selector_distance") {
        this.useDistance = true;
        this.useDistanceRange = o.getFieldValue("RANGE") === "TRUE";
      } else if (o.type === "ez_selector_name") {
        this.useName = true;
      }
    }
    this.updateShape();
  },
  updateShape: function () {
    if (this.useDistance) {
      if (!this.useDistanceRange) {
        if (!this.getInput("distance")) {
          if (this.getInput("distance_range")) this.removeInput("distance_range");
          var in1 = this.appendDummyInput("distance");
          in1.appendField("距离");
          in1.appendField(new Blockly.FieldNumber(5, 0, null, 0), "distance");
          in1.appendField("格");
        }
      } else {
        if (!this.getInput("distance_range")) {
          if (this.getInput("distance")) this.removeInput("distance");
          var in2 = this.appendDummyInput("distance_range");
          in2.appendField("距离");
          in2.appendField(new Blockly.FieldNumber(5, 0, null, 0), "range_from");
          in2.appendField("~");
          in2.appendField(new Blockly.FieldNumber(10, 0, null, 0), "range_to");
          in2.appendField("格");
        }
      }
    } else {
      if (this.getInput("distance")) this.removeInput("distance");
      if (this.getInput("distance_range")) this.removeInput("distance_range");
    }

    if (this.useName) {
      if (!this.getInput("name")) {
        var in3 = this.appendDummyInput("name");
        in3.appendField("名字");
        in3.appendField(new Blockly.FieldTextInput("Player"), "name");
      }
    } else if (this.getInput("name")) this.removeInput("name");
  }
}, undefined, ["ez_selector_distance", "ez_selector_name"]);

Blockly.Extensions.registerMutator("ez_tp_mutator", {
  direction: "KEEP_ORIGINAL",
  mutationToDom: function () {
    var c = Blockly.utils.xml.createElement("mutation");
    c.setAttribute("direction", this.DIRECTION_MODE.validate(this.direction));
    return c;
  },
  domToMutation: function (xml) {
    this.direction = this.DIRECTION_MODE.validate(xml.getAttribute("direction"));
    this.updateShape();
  },
  saveExtraState: function () {
    return { direction: this.DIRECTION_MODE.validate(this.direction) };
  },
  loadExtraState: function (s) {
    this.direction = this.DIRECTION_MODE.validate(s.direction);
    this.updateShape();
  },
  decompose: function (workspace) {
    var root = workspace.newBlock("ez_tp_direction");
    root.initSvg();
    root.setFieldValue(this.direction, "DIRECTION");
    return root;
  },
  compose: function (root) {
    this.direction = root.getFieldValue("DIRECTION");
    this.updateShape();
  },
  updateShape: function () {
    if (this.direction === "KEEP_ORIGINAL") {
      if (!this.getInput("origin")) {
        this.removeDirInputs();
        if (this.getInput("change")) this.removeInput("change");
        var in1 = this.appendDummyInput("origin");
        in1.appendField("移动");
      }
    } else {
      if (!this.getInput("change")) {
        this.removeDirInputs();
        if (this.getInput("origin")) this.removeInput("origin");
        var in2 = this.appendDummyInput("change");
        in2.appendField("移动并");
      }
    }
    if (this.direction === "DEFINE_FACING" && !this.getInput("facing")) {
      this.removeDirInputs();
      var in3 = this.appendDummyInput("facing");
      in3.appendField("X:");
      in3.appendField(new Blockly.FieldNumber(180, -180, 180, 0), "direction_x");
      in3.appendField("Y:");
      in3.appendField(new Blockly.FieldNumber(90, -90, 90, 0), "direction_y");
      in3.appendField("朝向");
    }
    if (this.direction === "DEFINE_POS" && !this.getInput("pos")) {
      this.removeDirInputs();
      var inp = this.appendValueInput("pos");
      inp.setCheck("String");
      inp.setShadowDom(Blockly.Xml.textToDom('<xml><shadow type="ez_type_pos"></shadow></xml>').children[0]);
      var lbl = this.appendDummyInput("label");
      lbl.appendField("朝向坐标");
    }
    if (this.direction === "DEFINE_ENTITY" && !this.getInput("entity")) {
      this.removeDirInputs();
      var ine = this.appendValueInput("entity");
      ine.setCheck("String");
      ine.setShadowDom(Blockly.Xml.textToDom('<xml><shadow type="ez_type_selector_nomutator"></shadow></xml>').children[0]);
      var lbl2 = this.appendDummyInput("label2");
      lbl2.appendField("朝向实体");
    }
  },
  removeDirInputs: function () {
    var names = ["facing", "pos", "entity", "label", "label2"];
    for (var i = 0; i < names.length; i++) {
      if (this.getInput(names[i])) this.removeInput(names[i]);
    }
  },
  DIRECTION_MODE: {
    KEEP_ORIGINAL: "KEEP_ORIGINAL", DEFINE_FACING: "DEFINE_FACING",
    DEFINE_POS: "DEFINE_POS", DEFINE_ENTITY: "DEFINE_ENTITY",
    validate: function (s) {
      var u = String(s || "").toUpperCase();
      if (u === "KEEP_ORIGINAL" || u === "DEFINE_FACING" || u === "DEFINE_POS" || u === "DEFINE_ENTITY") return u;
      return "KEEP_ORIGINAL";
    }
  }
}, null, null);

// ===== 生成器：Java =====
var javaGenerator = new Blockly.Generator('Java');

var JAVA_ORDER = {
  ATOMIC: 0, MEMBER: 1, UNARY_POSTFIX: 2, UNARY_PREFIX: 3,
  MULTIPLICATIVE: 4, ADDITIVE: 5, SHIFT: 6, RELATIONAL: 7, EQUALITY: 8,
  BIT_AND: 9, BIT_XOR: 10, BIT_OR: 11, LOGICAL_AND: 12, LOGICAL_OR: 13,
  CONDITIONAL: 14, NONE: 99
};

javaGenerator.scrub_ = function (block, code, thisOnly) {
  var nextBlock = block.nextConnection && block.nextConnection.targetBlock();
  if (nextBlock && !thisOnly) {
    return code + javaGenerator.blockToCode(nextBlock);
  }
  return code;
};

/** 取字符串型输入的代码，没接东西时用空字符串字面量。 */
function cbStrCode(block, name) {
  var c = javaGenerator.valueToCode(block, name, JAVA_ORDER.NONE);
  return (c === null || c === "" || c === undefined) ? '""' : c;
}

/** 取 field_input 里的名单/键名，并转义成 Java 字符串字面量（支持中文）。 */
function cbKey(block, name) {
  var raw = block.getFieldValue(name);
  if (raw === null || raw === undefined) raw = "";
  return '"' + String(raw).replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
}

/** 读取 mutator 动态添加的字段（字段不存在时返回空串，避免 getFieldValue 抛错）。 */
function ezField(block, name) {
  var f = block.getField(name);
  return f ? f.getValue() : "";
}

javaGenerator.forBlock = {
  "math_number": function (block) {
    return [String(block.getFieldValue("NUM")), JAVA_ORDER.ATOMIC];
  },

  // ----- 输入/输出 -----
  "cb_cin": function (block) {
    var ch = block.getFieldValue("CHANNEL");
    var expr = "ctx.readInput(" + ch + ")";
    if (block.outputConnection && !block.outputConnection.targetConnection) {
      return expr + ";\n";
    }
    return [expr, JAVA_ORDER.ATOMIC];
  },
  "cb_cin_all": function (block) {
    return ["ctx.readInputMax()", JAVA_ORDER.MEMBER];
  },
  "cb_input_changed": function (block) {
    var ch = block.getFieldValue("CHANNEL");
    var expr = "ctx.inputChanged(" + ch + ")";
    if (block.outputConnection && !block.outputConnection.targetConnection) {
      return expr + ";\n";
    }
    return [expr, JAVA_ORDER.ATOMIC];
  },

  // ----- 字符串数组（一维）-----
  "cb_set_string": function (block) {
    return 'ctx.setString(' + cbKey(block, "KEY") + ', ' + cbStrCode(block, "VALUE") + ');\n';
  },
  "cb_get_string": function (block) {
    return ["ctx.getString(" + cbKey(block, "KEY") + ")", JAVA_ORDER.MEMBER];
  },
  "cb_array_add": function (block) {
    return 'ctx.arrayAdd(' + cbKey(block, "KEY") + ', ' + cbStrCode(block, "VALUE") + ');\n';
  },
  "cb_array_add_once": function (block) {
    return 'ctx.arrayAddOnce(' + cbKey(block, "KEY") + ', ' + cbStrCode(block, "VALUE") + ');\n';
  },
  "cb_array_remove": function (block) {
    return 'ctx.arrayRemove(' + cbKey(block, "KEY") + ', ' + cbStrCode(block, "VALUE") + ');\n';
  },
  "cb_array_clear": function (block) {
    return 'ctx.arrayClear(' + cbKey(block, "KEY") + ');\n';
  },
  "cb_array_size": function (block) {
    return ["ctx.arraySize(" + cbKey(block, "KEY") + ")", JAVA_ORDER.MEMBER];
  },
  "cb_array_get": function (block) {
    var i = javaGenerator.valueToCode(block, "IDX", JAVA_ORDER.NONE) || "0";
    return ["ctx.arrayGet(" + cbKey(block, "KEY") + ", (int)(" + i + "))", JAVA_ORDER.MEMBER];
  },
  "cb_array_find": function (block) {
    return ["ctx.arrayFind(" + cbKey(block, "KEY") + ", " + cbStrCode(block, "VALUE") + ")", JAVA_ORDER.MEMBER];
  },
  "cb_array_join": function (block) {
    return ["ctx.arrayJoin(" + cbKey(block, "KEY") + ", " + cbStrCode(block, "SEP") + ")", JAVA_ORDER.MEMBER];
  },

  // ----- 字符串二维数组 -----
  "cb_array2d_init": function (block) {
    var key = cbKey(block, "KEY");
    var cols = parseInt(block.getFieldValue("COLS"), 10);
    if (isNaN(cols) || cols < 1) cols = 1;
    if (cols > 8) cols = 8;
    var rows = parseInt(block.getFieldValue("ROWS"), 10);
    if (isNaN(rows) || rows < 1) rows = 1;
    if (rows > 8) rows = 8;
    var code = 'ctx.array2DClear(' + key + ');\n';
    code += 'ctx.array2DSetCols(' + key + ', ' + cols + ');\n';
    for (var r = 0; r < rows; r++) {
      for (var c = 0; c < cols; c++) {
        var v = javaGenerator.valueToCode(block, 'R' + r + 'C' + c, JAVA_ORDER.NONE) || '""';
        code += 'ctx.array2DSet(' + key + ', ' + r + ', ' + c + ', ' + v + ');\n';
      }
    }
    return code;
  },
  "cb_array2d_set": function (block) {
    var r = javaGenerator.valueToCode(block, "ROW", JAVA_ORDER.NONE) || "0";
    var c = javaGenerator.valueToCode(block, "COL", JAVA_ORDER.NONE) || "0";
    return 'ctx.array2DSet(' + cbKey(block, "KEY") + ', (int)(' + r + '), (int)(' + c + '), '
        + cbStrCode(block, "VALUE") + ');\n';
  },
  "cb_array2d_get": function (block) {
    var r = javaGenerator.valueToCode(block, "ROW", JAVA_ORDER.NONE) || "0";
    var c = javaGenerator.valueToCode(block, "COL", JAVA_ORDER.NONE) || "0";
    return ["ctx.array2DGet(" + cbKey(block, "KEY") + ", (int)(" + r + "), (int)(" + c + "))",
            JAVA_ORDER.MEMBER];
  },
  "cb_array2d_rows": function (block) {
    return ["ctx.array2DRows(" + cbKey(block, "KEY") + ")", JAVA_ORDER.MEMBER];
  },
  "cb_array2d_cols": function (block) {
    return ["ctx.array2DCols(" + cbKey(block, "KEY") + ")", JAVA_ORDER.MEMBER];
  },
  "cb_array2d_find": function (block) {
    return ["ctx.array2DFind(" + cbKey(block, "KEY") + ", " + cbStrCode(block, "VALUE") + ")",
            JAVA_ORDER.MEMBER];
  },
  "cb_array2d_row_join": function (block) {
    var r = javaGenerator.valueToCode(block, "ROW", JAVA_ORDER.NONE) || "0";
    return ["ctx.array2DRowJoin(" + cbKey(block, "KEY") + ", (int)(" + r + "), "
            + cbStrCode(block, "SEP") + ")", JAVA_ORDER.MEMBER];
  },
  "cb_array2d_clear": function (block) {
    return 'ctx.array2DClear(' + cbKey(block, "KEY") + ');\n';
  },

  // ----- 玩家 -----
  "cb_nearest_player": function (block) {
    return ["ctx.nearestPlayer()", JAVA_ORDER.MEMBER];
  },
  "cb_nearest_player_r": function (block) {
    var r = javaGenerator.valueToCode(block, "R", JAVA_ORDER.NONE) || "64";
    return ["ctx.nearestPlayer(" + r + ")", JAVA_ORDER.MEMBER];
  },
  "cb_player_count": function (block) {
    return ["ctx.playerCount()", JAVA_ORDER.MEMBER];
  },
  "cb_who_used": function (block) {
    var dx = javaGenerator.valueToCode(block, "DX", JAVA_ORDER.NONE) || "0";
    var dy = javaGenerator.valueToCode(block, "DY", JAVA_ORDER.NONE) || "0";
    var dz = javaGenerator.valueToCode(block, "DZ", JAVA_ORDER.NONE) || "0";
    return ["ctx.whoUsed((int)(" + dx + "), (int)(" + dy + "), (int)(" + dz + "))", JAVA_ORDER.MEMBER];
  },
  "cb_who_used_nearby": function (block) {
    var r = javaGenerator.valueToCode(block, "R", JAVA_ORDER.NONE) || "3";
    return ["ctx.whoUsedNearby(" + r + ")", JAVA_ORDER.MEMBER];
  },
  "cb_cmd_as": function (block) {
    return 'ctx.executeCommandAs(' + cbStrCode(block, "NAME") + ', ' + cbStrCode(block, "CMD") + ');\n';
  },

  // ----- execute 条件判断（带返回值）-----
  "cb_cmd_test": function (block) {
    return ["(ctx.executeCommandResult(" + cbStrCode(block, "CMD") + ") > 0)", JAVA_ORDER.RELATIONAL];
  },
  "cb_cmd_result": function (block) {
    return ["ctx.executeCommandResult(" + cbStrCode(block, "CMD") + ")", JAVA_ORDER.MEMBER];
  },
  "cb_cmd_result_as": function (block) {
    return ["ctx.executeCommandResultAs(" + cbStrCode(block, "NAME") + ", " + cbStrCode(block, "CMD") + ")",
            JAVA_ORDER.MEMBER];
  },

  // ----- 记分板读写 -----
  "cb_get_score": function (block) {
    var obj = '"' + (block.getFieldValue("OBJ") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
    return ["ctx.getScore(" + obj + ", " + cbStrCode(block, "PLAYER") + ")", JAVA_ORDER.MEMBER];
  },
  "cb_set_score": function (block) {
    var obj = '"' + (block.getFieldValue("OBJ") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.NONE) || "0";
    return "ctx.setScore(" + obj + ", " + cbStrCode(block, "PLAYER") + ", (int)(" + v + "));\n";
  },
  "cb_add_score": function (block) {
    var obj = '"' + (block.getFieldValue("OBJ") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
    var d = javaGenerator.valueToCode(block, "DELTA", JAVA_ORDER.NONE) || "0";
    return "ctx.addScore(" + obj + ", " + cbStrCode(block, "PLAYER") + ", (int)(" + d + "));\n";
  },

  // ----- execute 条件命令（独立板块，专做判断）-----
  "cb_exec_if_block": function (block) {
    var dx = block.getFieldValue("DX") || "0";
    var dy = block.getFieldValue("DY") || "0";
    var dz = block.getFieldValue("DZ") || "0";
    var b = cbStrCode(block, "BLOCK");
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute if block ~' + dx + ' ~' + dy + ' ~' + dz + ' " + ' + b + ' + " run " + ' + cmd + ');\n';
  },
  "cb_exec_if_entity": function (block) {
    var sel = cbStrCode(block, "SEL");
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute if entity " + ' + sel + ' + " run " + ' + cmd + ');\n';
  },
  "cb_exec_unless_entity": function (block) {
    var sel = cbStrCode(block, "SEL");
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute unless entity " + ' + sel + ' + " run " + ' + cmd + ');\n';
  },
  "cb_exec_if_items": function (block) {
    var sel = cbStrCode(block, "SEL");
    var slot = cbStrCode(block, "SLOT");
    var item = cbStrCode(block, "ITEM");
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute if items entity " + ' + sel + ' + " " + ' + slot + ' + " " + ' + item + ' + " run " + ' + cmd + ');\n';
  },
  "cb_exec_if_predicate": function (block) {
    var pred = cbStrCode(block, "PRED");
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute if predicate " + ' + pred + ' + " run " + ' + cmd + ');\n';
  },
  "cb_exec_as_at": function (block) {
    var sel = cbStrCode(block, "SEL");
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute as " + ' + sel + ' + " at @s run " + ' + cmd + ');\n';
  },
  "cb_exec_as": function (block) {
    var sel = cbStrCode(block, "SEL");
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute as " + ' + sel + ' + " run " + ' + cmd + ');\n';
  },
  "cb_exec_at": function (block) {
    var sel = cbStrCode(block, "SEL");
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute at " + ' + sel + ' + " run " + ' + cmd + ');\n';
  },
  "cb_exec_positioned": function (block) {
    var x = block.getFieldValue("X") || "0";
    var y = block.getFieldValue("Y") || "0";
    var z = block.getFieldValue("Z") || "0";
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute positioned ' + x + ' ' + y + ' ' + z + ' run " + ' + cmd + ');\n';
  },
  "cb_exec_store_result": function (block) {
    var p = cbStrCode(block, "PLAYER");
    var obj = '"' + (block.getFieldValue("OBJ") || "result").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute store result score " + ' + p + ' + " " + ' + obj + ' + " run " + ' + cmd + ');\n';
  },
  "cb_exec_if_score": function (block) {
    var p = cbStrCode(block, "PLAYER");
    var obj = '"' + (block.getFieldValue("OBJ") || "money").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
    var op = block.getFieldValue("OP") || "=";
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.NONE) || "0";
    var cmd = cbStrCode(block, "CMD");
    return 'ctx.executeCommand("execute if score " + ' + p + ' + " " + ' + obj + ' + " ' + op + ' " + String.valueOf((int)(' + v + ')) + " run " + ' + cmd + ');\n';
  },
  "cb_array_contains": function (block) {
    var key = '"' + (block.getFieldValue("KEY") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
    var v = cbStrCode(block, "VALUE");
    return ['ctx.arrayFind(' + key + ', ' + v + ') >= 0', JAVA_ORDER.RELATIONAL];
  },
  "cb_exec_if_array_value": function (block) {
    var key = '"' + (block.getFieldValue("KEY") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
    var v = cbStrCode(block, "VALUE");
    var cmd = cbStrCode(block, "CMD");
    return 'if (ctx.arrayFind(' + key + ', ' + v + ') >= 0) { ctx.executeCommand(' + cmd + '); }\n';
  },
  "cb_exec_unless_array": function (block) {
    var key = '"' + (block.getFieldValue("KEY") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
    var v = cbStrCode(block, "VALUE");
    var cmd = cbStrCode(block, "CMD");
    return 'if (ctx.arrayFind(' + key + ', ' + v + ') < 0) { ctx.executeCommand(' + cmd + '); }\n';
  },
  "cb_value_changed": function (block) {
    var keyRaw = block.getFieldValue("KEY") || "";
    var key = keyRaw.replace(/\\/g, "\\\\").replace(/"/g, '\\"');
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.NONE) || "0";
    var expr = 'ctx.valueChanged("' + key + '", (int)(' + v + '))';
    if (block.outputConnection && !block.outputConnection.targetConnection) {
      return expr + ";\n";
    }
    return [expr, JAVA_ORDER.ATOMIC];
  },
  "cb_cout": function (block) {
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.NONE) || "0";
    return "ctx.writeOutput(" + block.getFieldValue("CHANNEL") + ", (int)(" + v + "));\n";
  },
  "cb_cout_all": function (block) {
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.NONE) || "0";
    return "ctx.writeOutputAll((int)(" + v + "));\n";
  },
  "cb_debug_inputs": function (block) {
    return "ctx.sendMessage(ctx.debugInputs());\n";
  },

  // ----- 变量（声明为类字段，跨作用域可见）-----
  "cb_var_get": function (block) {
    var name = sanitizeIdent(block.getFieldValue("NAME")) || "x";
    if (block.outputConnection && !block.outputConnection.targetConnection) {
      return name + ";\n";
    }
    return [name, JAVA_ORDER.ATOMIC];
  },
  "cb_var_decl": function (block) {
    var name = sanitizeIdent(block.getFieldValue("NAME")) || "x";
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.NONE) || "0";
    return name + " = (int)(" + v + ");\n";
  },
  "cb_assign": function (block) {
    var name = sanitizeIdent(block.getFieldValue("NAME")) || "x";
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.NONE) || "0";
    return name + " = (int)(" + v + ");\n";
  },

  // ----- 逻辑 / 位运算 -----
  "cb_negate": function (block) {
    var op = block.getFieldValue("OP") === "BNOT" ? "~" : "!";
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.UNARY_PREFIX) || "0";
    return [op + v, JAVA_ORDER.UNARY_PREFIX];
  },
  "cb_bitwise": function (block) {
    var op = block.getFieldValue("OP");
    var order = (op === "&") ? JAVA_ORDER.BIT_AND : (op === "^") ? JAVA_ORDER.BIT_XOR
      : (op === "|") ? JAVA_ORDER.BIT_OR : JAVA_ORDER.SHIFT;
    var a = javaGenerator.valueToCode(block, "A", order) || "0";
    var b = javaGenerator.valueToCode(block, "B", order) || "0";
    return [a + " " + op + " " + b, order];
  },
  "cb_modulo": function (block) {
    var a = javaGenerator.valueToCode(block, "A", JAVA_ORDER.MULTIPLICATIVE) || "0";
    var b = javaGenerator.valueToCode(block, "B", JAVA_ORDER.MULTIPLICATIVE) || "0";
    return [a + " % " + b, JAVA_ORDER.MULTIPLICATIVE];
  },

  // ----- 循环 / 控制流 -----
  "cb_for": function (block) {
    var vr = block.getFieldValue("VAR");
    var from = javaGenerator.valueToCode(block, "FROM", JAVA_ORDER.ATOMIC) || "0";
    var to = javaGenerator.valueToCode(block, "TO", JAVA_ORDER.ATOMIC) || "0";
    var body = javaGenerator.statementToCode(block, "DO");
    return "for (int " + vr + " = (int)(" + from + "); " + vr + " < (int)(" + to + "); " + vr + "++) {\n" + body + "}\n";
  },
  /**
   * while 循环：条件为真时持续执行 body（在当前后台线程真循环，不每 tick 重入）。
   * 若循环体内无延时，建议加"等待 N 刻"积木让出 CPU，否则占用线程会导致看门狗超时（10秒）。
   * 被重载/中断时会自动退出。
   */
  "cb_while": function (block) {
    var cond = javaGenerator.valueToCode(block, "COND", JAVA_ORDER.NONE) || "true";
    var body = javaGenerator.statementToCode(block, "DO");
    return "while (" + cond + ") {\n" + body + "}\n";
  },
  /**
   * 永久循环：无条件永久执行 body（while(true)）。
   * 与「当xxx则循环」根本不同：本块没有任何条件，永远循环。
   * 循环体内建议含"等待"积木（等待N刻/等待N毫秒）让出CPU，避免占满一个核心；缺省也会一直运行不中断。
   * 被重载/中断时自动退出。
   */
  "cb_loop_forever": function (block) {
    var body = javaGenerator.statementToCode(block, "DO");
    return "while (true) {\n" + body + "}\n";
  },
  /**
   * do-while 循环：至少执行一次 body，条件为真时继续循环。
   * 同 while 注意事项。
   */
  "cb_do_while": function (block) {
    var body = javaGenerator.statementToCode(block, "DO");
    var cond = javaGenerator.valueToCode(block, "COND", JAVA_ORDER.NONE) || "true";
    return "do {\n" + body + "} while (" + cond + ");\n";
  },
  "cb_every": function (block) {
    var n = javaGenerator.valueToCode(block, "N", JAVA_ORDER.ATOMIC) || "1";
    var body = javaGenerator.statementToCode(block, "DO");
    return "if ((" + n + ") > 0 && tick % (" + n + ") == 0) {\n" + body + "}\n";
  },
  "cb_sleep_ticks": function (block) {
    var n = javaGenerator.valueToCode(block, "N", JAVA_ORDER.ATOMIC) || "1";
    return "ctx.sleepTicks((long)(" + n + "));\n";
  },
  "cb_sleep_sec": function (block) {
    var n = javaGenerator.valueToCode(block, "N", JAVA_ORDER.ATOMIC) || "1";
    return "ctx.sleepTicks((long)((" + n + ") * 20L));\n";
  },
  "cb_sleep_ms": function (block) {
    var n = javaGenerator.valueToCode(block, "N", JAVA_ORDER.ATOMIC) || "1";
    // 最低 1 tick (50ms)
    return "ctx.sleepTicks(Math.max(1L, (long)((" + n + ") * 20L / 1000L)));\n";
  },
  "cb_break": function (block) { return "break;\n"; },
  "cb_continue": function (block) { return "continue;\n"; },

  // ----- 数学 -----
  "math_arithmetic": function (block) {
    var op = block.getFieldValue("OP");
    if (op === "POWER") {
      var a = javaGenerator.valueToCode(block, "A", JAVA_ORDER.ATOMIC) || "0";
      var b = javaGenerator.valueToCode(block, "B", JAVA_ORDER.ATOMIC) || "0";
      return ["Math.pow(" + a + ", " + b + ")", JAVA_ORDER.MEMBER];
    }
    var sym = { ADD: "+", MINUS: "-", MULTIPLY: "*", DIVIDE: "/" }[op] || "+";
    var order = (sym === "+" || sym === "-") ? JAVA_ORDER.ADDITIVE : JAVA_ORDER.MULTIPLICATIVE;
    var a = javaGenerator.valueToCode(block, "A", order) || "0";
    var b = javaGenerator.valueToCode(block, "B", order) || "0";
    return [a + " " + sym + " " + b, order];
  },
  "logic_compare": function (block) {
    var op = { EQ: "==", NEQ: "!=", LT: "<", LTE: "<=", GT: ">", GTE: ">=" }[block.getFieldValue("OP")] || "==";
    var a = javaGenerator.valueToCode(block, "A", JAVA_ORDER.EQUALITY) || "0";
    var b = javaGenerator.valueToCode(block, "B", JAVA_ORDER.EQUALITY) || "0";
    return [a + " " + op + " " + b, JAVA_ORDER.EQUALITY];
  },
  "logic_operation": function (block) {
    var op = block.getFieldValue("OP") === "AND" ? "&&" : "||";
    var order = op === "&&" ? JAVA_ORDER.LOGICAL_AND : JAVA_ORDER.LOGICAL_OR;
    var a = javaGenerator.valueToCode(block, "A", order) || "0";
    var b = javaGenerator.valueToCode(block, "B", order) || "0";
    return [a + " " + op + " " + b, order];
  },
  "controls_if": function (block) {
    var cond = javaGenerator.valueToCode(block, "IF0", JAVA_ORDER.NONE) || "0";
    var thenB = javaGenerator.statementToCode(block, "DO0");
    var elseB = block.getInput("ELSE") ? javaGenerator.statementToCode(block, "ELSE") : null;
    var code = "if (" + cond + ") {\n" + thenB + "}";
    if (elseB) code += " else {\n" + elseB + "}";
    return code + "\n";
  },
  "cb_math1": function (block) {
    var fn = block.getFieldValue("FN");
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.ATOMIC) || "0";
    return ["Math." + fn + "(" + v + ")", JAVA_ORDER.MEMBER];
  },
  "cb_math2": function (block) {
    var fn = block.getFieldValue("FN");
    var a = javaGenerator.valueToCode(block, "A", JAVA_ORDER.ATOMIC) || "0";
    var b = javaGenerator.valueToCode(block, "B", JAVA_ORDER.ATOMIC) || "0";
    return ["Math." + fn + "(" + a + ", " + b + ")", JAVA_ORDER.MEMBER];
  },
  "cb_math3": function (block) {
    var val = javaGenerator.valueToCode(block, "VAL", JAVA_ORDER.ATOMIC) || "0";
    var mn = javaGenerator.valueToCode(block, "MIN", JAVA_ORDER.ATOMIC) || "0";
    var mx = javaGenerator.valueToCode(block, "MAX", JAVA_ORDER.ATOMIC) || "0";
    return ["Math.max(" + mn + ", Math.min(" + val + ", " + mx + "))", JAVA_ORDER.MEMBER];
  },
  "cb_random": function (block) { return ["Math.random()", JAVA_ORDER.MEMBER]; },
  "cb_random_int": function (block) {
    var mn = javaGenerator.valueToCode(block, "MIN", JAVA_ORDER.ATOMIC) || "0";
    var mx = javaGenerator.valueToCode(block, "MAX", JAVA_ORDER.ATOMIC) || "100";
    return ["(int)(Math.random() * ((" + mx + ") - (" + mn + ") + 1)) + (" + mn + ")", JAVA_ORDER.UNARY_PREFIX];
  },
  "cb_ternary": function (block) {
    var cond = javaGenerator.valueToCode(block, "COND", JAVA_ORDER.NONE) || "true";
    var thenV = javaGenerator.valueToCode(block, "THEN", JAVA_ORDER.CONDITIONAL) || "0";
    var elseV = javaGenerator.valueToCode(block, "ELSE", JAVA_ORDER.CONDITIONAL) || "0";
    return ["(" + cond + ") ? (" + thenV + ") : (" + elseV + ")", JAVA_ORDER.CONDITIONAL];
  },

  // ----- 字符串 -----
  "cb_text": function (block) {
    var text = block.getFieldValue("TEXT").replace(/\\/g, "\\\\").replace(/"/g, '\\"').replace(/\n/g, "\\n");
    return ['"' + text + '"', JAVA_ORDER.ATOMIC];
  },
  "cb_str_length": function (block) {
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.MEMBER) || '""';
    return ["(" + v + ").length()", JAVA_ORDER.MEMBER];
  },
  "cb_str_concat": function (block) {
    var a = javaGenerator.valueToCode(block, "A", JAVA_ORDER.ADDITIVE) || '""';
    var b = javaGenerator.valueToCode(block, "B", JAVA_ORDER.ADDITIVE) || '""';
    return ["(" + a + " + " + b + ")", JAVA_ORDER.ADDITIVE];
  },
  "cb_str_substring": function (block) {
    var s = javaGenerator.valueToCode(block, "STR", JAVA_ORDER.MEMBER) || '""';
    var start = javaGenerator.valueToCode(block, "START", JAVA_ORDER.ATOMIC) || "0";
    var len = javaGenerator.valueToCode(block, "LEN", JAVA_ORDER.ATOMIC) || "1";
    return ["(" + s + ").substring((int)(" + start + "), (int)(" + start + ") + (int)(" + len + "))", JAVA_ORDER.MEMBER];
  },
  "cb_str_indexof": function (block) {
    var needle = javaGenerator.valueToCode(block, "NEEDLE", JAVA_ORDER.MEMBER) || '""';
    var haystack = javaGenerator.valueToCode(block, "HAYSTACK", JAVA_ORDER.MEMBER) || '""';
    return ["(" + haystack + ").indexOf(" + needle + ")", JAVA_ORDER.MEMBER];
  },
  "cb_str_contains": function (block) {
    var haystack = javaGenerator.valueToCode(block, "HAYSTACK", JAVA_ORDER.MEMBER) || '""';
    var needle = javaGenerator.valueToCode(block, "NEEDLE", JAVA_ORDER.MEMBER) || '""';
    return ["(" + haystack + ").contains(" + needle + ")", JAVA_ORDER.MEMBER];
  },
  "cb_str_equals": function (block) {
    var a = javaGenerator.valueToCode(block, "A", JAVA_ORDER.MEMBER) || '""';
    var b = javaGenerator.valueToCode(block, "B", JAVA_ORDER.MEMBER) || '""';
    return ["(" + a + ").equals(" + b + ")", JAVA_ORDER.MEMBER];
  },
  "cb_str_trim": function (block) {
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.MEMBER) || '""';
    return ["(" + v + ").trim()", JAVA_ORDER.MEMBER];
  },
  "cb_str_upper": function (block) {
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.MEMBER) || '""';
    return ["(" + v + ").toUpperCase()", JAVA_ORDER.MEMBER];
  },
  "cb_str_lower": function (block) {
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.MEMBER) || '""';
    return ["(" + v + ").toLowerCase()", JAVA_ORDER.MEMBER];
  },
  "cb_str_replace": function (block) {
    var s = javaGenerator.valueToCode(block, "STR", JAVA_ORDER.MEMBER) || '""';
    var oldV = javaGenerator.valueToCode(block, "OLD", JAVA_ORDER.MEMBER) || '""';
    var newV = javaGenerator.valueToCode(block, "NEW", JAVA_ORDER.MEMBER) || '""';
    return ["(" + s + ").replace(" + oldV + ", " + newV + ")", JAVA_ORDER.MEMBER];
  },
  "cb_str_charat": function (block) {
    var s = javaGenerator.valueToCode(block, "STR", JAVA_ORDER.MEMBER) || '""';
    var idx = javaGenerator.valueToCode(block, "INDEX", JAVA_ORDER.ATOMIC) || "0";
    return ["String.valueOf((" + s + ").charAt((int)(" + idx + ")))", JAVA_ORDER.MEMBER];
  },
  "cb_num_to_str": function (block) {
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.MEMBER) || "0";
    return ["String.valueOf(" + v + ")", JAVA_ORDER.MEMBER];
  },
  "cb_str_to_num": function (block) {
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.MEMBER) || '""';
    return ["Double.parseDouble(" + v + ")", JAVA_ORDER.MEMBER];
  },

  // ----- 类型转换 -----
  "cb_cast": function (block) {
    var type = block.getFieldValue("TYPE");
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.UNARY_PREFIX) || "0";
    if (type === "String") return ["String.valueOf(" + v + ")", JAVA_ORDER.MEMBER];
    return ["(" + type + ")(" + v + ")", JAVA_ORDER.UNARY_PREFIX];
  },

  // ----- 状态 / 计时 -----
  "cb_state_get": function (block) {
    var name = (block.getFieldValue("NAME") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"').replace(/\n/g, " ");
    return ["ctx.getStateInt(\"" + name + "\")", JAVA_ORDER.ATOMIC];
  },
  "cb_state_set": function (block) {
    var name = (block.getFieldValue("NAME") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"').replace(/\n/g, " ");
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.NONE) || "0";
    return "ctx.setState(\"" + name + "\", (int)(" + v + "));\n";
  },
  "cb_tick": function (block) { return ["tick", JAVA_ORDER.ATOMIC]; },
  "cb_seconds": function (block) { return ["tick / 20", JAVA_ORDER.MULTIPLICATIVE]; },

  // ----- 自定义过程 -----
  "cb_procedure_def": function (block) {
    var name = sanitizeIdent(block.getFieldValue("NAME")) || "myProc";
    var param = sanitizeIdent(block.getFieldValue("PARAM"));
    var body = javaGenerator.statementToCode(block, "BODY");
    // 过程定义用标记包住方法体，save() 的 extractProcedures 会把它抽成类级方法
    var marker = param ? (name + " " + param) : (name + " NONE");
    return "// PROC_DEF_START " + marker + "\n" + body + "\n// PROC_DEF_END\n";
  },
  "cb_procedure_call": function (block) {
    var name = sanitizeIdent(block.getFieldValue("NAME")) || "myProc";
    // ARG 留空 → 无参调用；否则与定义侧（PARAM 空 = NONE）保持一致
    var arg = javaGenerator.valueToCode(block, "ARG", JAVA_ORDER.ATOMIC);
    if (!arg) return name + "();\n";
    return name + "((int)(" + arg + "));\n";
  },

  // 导入库
  "cb_import_preset": function (block) { return ""; },
  "cb_import_custom": function (block) { return ""; },

  // ----- 控制台 / 聊天框 -----
  "cb_console_msg": function (block) {
    var text = javaGenerator.valueToCode(block, "TEXT", JAVA_ORDER.NONE) || '"(空)"';
    return "ctx.sendMessage(" + text + ");\n";
  },
  "cb_console_click": function (block) {
    var text = javaGenerator.valueToCode(block, "TEXT", JAVA_ORDER.NONE) || '"链接"';
    var url = (block.getFieldValue("URL") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"').replace(/\n/g, " ");
    return "ctx.sendClickable(" + text + ", \"" + url + "\");\n";
  },
  "cb_console_sound": function (block) {
    var sound = (block.getFieldValue("SOUND") || "block.note_block.harp").replace(/\\/g, "\\\\").replace(/"/g, '\\"');
    return "ctx.playSound(\"" + sound + "\");\n";
  },
  "cb_console_actionbar": function (block) {
    var text = javaGenerator.valueToCode(block, "TEXT", JAVA_ORDER.NONE) || '"(空)"';
    return "ctx.sendActionBar(" + text + ");\n";
  },
  "cb_console_title": function (block) {
    var text = javaGenerator.valueToCode(block, "TEXT", JAVA_ORDER.NONE) || '"(空)"';
    return "ctx.sendTitle(" + text + ");\n";
  },

  // ----- 音频 -----
  "cb_audio_play": function (block) {
    var file = (block.getFieldValue("FILE") || "ding.mp3").replace(/\\/g, "\\\\").replace(/"/g, '\\"');
    var vol = javaGenerator.valueToCode(block, "VOL", JAVA_ORDER.ATOMIC) || "1.0";
    return "ctx.playAudio(\"" + file + "\", (float)(" + vol + "));\n";
  },
  "cb_audio_stop_all": function (block) {
    return "ctx.stopAudio();\n";
  },
  "cb_audio_stop_file": function (block) {
    var file = (block.getFieldValue("FILE") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"');
    return "ctx.stopAudio(\"" + file + "\");\n";
  },

  // ----- 第二窗口特效（唇色叠加 / 重绘）-----
  "cb_set_lip_color": function (block) {
    var r = javaGenerator.valueToCode(block, "R", JAVA_ORDER.ATOMIC) || "0";
    var g = javaGenerator.valueToCode(block, "G", JAVA_ORDER.ATOMIC) || "0";
    var b = javaGenerator.valueToCode(block, "B", JAVA_ORDER.ATOMIC) || "0";
    var a = javaGenerator.valueToCode(block, "A", JAVA_ORDER.ATOMIC) || "255";
    return "ctx.setLipColor((int)(" + r + "), (int)(" + g + "), (int)(" + b + "), (int)(" + a + "));\n";
  },
  "cb_clear_lip_color": function (block) {
    return "ctx.clearLipColor();\n";
  },
  "cb_render_second_window": function (block) {
    return "ctx.renderSecondWindow();\n";
  },
  "cb_set_second_window_source": function (block) {
    var src = javaGenerator.valueToCode(block, "SRC", JAVA_ORDER.ATOMIC) || '"blocks"';
    return "ctx.setSecondWindowSource(" + src + ");\n";
  },
  "cb_set_second_window_preset": function (block) {
    var on = javaGenerator.valueToCode(block, "ON", JAVA_ORDER.ATOMIC) || "true";
    return "ctx.setSecondWindowPresetEnabled(" + on + ");\n";
  },

  // ----- 可配置第二窗口（多窗口 + 自定义大小/位置/全屏/可关闭 + 窗口内文字）-----
  "cb_create_configurable_window": function (block) {
    var num = javaGenerator.valueToCode(block, "NUM", JAVA_ORDER.ATOMIC) || '""';
    var id  = javaGenerator.valueToCode(block, "ID",  JAVA_ORDER.ATOMIC) || '""';
    var w = javaGenerator.valueToCode(block, "W", JAVA_ORDER.ATOMIC) || "400";
    var h = javaGenerator.valueToCode(block, "H", JAVA_ORDER.ATOMIC) || "300";
    var x = javaGenerator.valueToCode(block, "X", JAVA_ORDER.ATOMIC) || "100";
    var y = javaGenerator.valueToCode(block, "Y", JAVA_ORDER.ATOMIC) || "100";
    var closable = block.getFieldValue("CLOSABLE") || "true";
    var full = block.getFieldValue("FULLSCREEN") || "true";
    var res = block.getFieldValue("RESIZABLE") || "true";
    var focusable = block.getFieldValue("FOCUSABLE") || "false";
    // 编号 = 内部唯一 key（数字/字符串统一 String.valueOf 兜底，不显示、不参与标题）
    // 窗口名 = 纯标题栏显示（去 § 码后由 setSecondWindowTitle 设置），不参与创建逻辑
    // ⚠️ 不声明局部变量（旧版声明 cbWinId，脚本里放两个创建窗口积木就会重复声明编译失败），
    //    编号处直接内联 String.valueOf 表达式，多积木互不冲突。
    return "ctx.createSecondWindow(String.valueOf(" + num + "), " + w + ", " + h + ", " + x + ", " + y + ", "
        + closable + ", " + full + ", " + res + ", " + focusable + ");\n"
        + "ctx.setSecondWindowTitle(String.valueOf(" + num + "), String.valueOf(" + id + "));\n";
  },
  "cb_resize_configurable_window": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var w = javaGenerator.valueToCode(block, "W", JAVA_ORDER.ATOMIC) || "400";
    var h = javaGenerator.valueToCode(block, "H", JAVA_ORDER.ATOMIC) || "300";
    return "ctx.resizeSecondWindow(" + id + ", " + w + ", " + h + ");\n";
  },
  "cb_toggle_configurable_fullscreen": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    return "ctx.toggleSecondWindowFullscreen(" + id + ");\n";
  },
  "cb_set_configurable_window_color": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var r = javaGenerator.valueToCode(block, "R", JAVA_ORDER.ATOMIC) || "0.0";
    var g = javaGenerator.valueToCode(block, "G", JAVA_ORDER.ATOMIC) || "0.0";
    var b = javaGenerator.valueToCode(block, "B", JAVA_ORDER.ATOMIC) || "0.0";
    var a = javaGenerator.valueToCode(block, "A", JAVA_ORDER.ATOMIC) || "1.0";
    return "ctx.setSecondWindowColor(" + id + ", " + r + ", " + g + ", " + b + ", " + a + ");\n";
  },
  "cb_set_configurable_window_text": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var txt = javaGenerator.valueToCode(block, "TEXT", JAVA_ORDER.ATOMIC) || '""';
    var size = javaGenerator.valueToCode(block, "SIZE", JAVA_ORDER.ATOMIC) || "24";
    var px = javaGenerator.valueToCode(block, "PX", JAVA_ORDER.ATOMIC) || "-1";
    var py = javaGenerator.valueToCode(block, "PY", JAVA_ORDER.ATOMIC) || "-1";
    var color = block.getFieldValue("COLOR") || "0xFFFFFFFF";
    // 颜色：预设直接取值；"CUSTOM" 时读 CUSTOM_HEX 文本框（调色板会同步更新它）
    var colorExpr;
    if (color === "CUSTOM") {
      var hex = (block.getFieldValue("CUSTOM_HEX") || "FFFFFF").trim().toUpperCase().replace(/^#/, "");
      if (hex.length === 6) hex = "FF" + hex;
      if (!/^[0-9A-F]{8}$/.test(hex)) hex = "FFFFFF";
      colorExpr = "0x" + hex;
    } else {
      colorExpr = color;
    }
    // 九宫格 anchor 固定 0,0，定位全靠像素坐标（-1 表示跟随）
    return "ctx.setSecondWindowTextEx(" + id + ", " + txt + ", " + size + ", 0, 0, " + colorExpr + ", (int)(" + px + "), (int)(" + py + "));\n";
  },
  "cb_hex_color": function (block) {
    var hex = (block.getFieldValue("HEX") || "FFFFFF").trim().toUpperCase().replace(/^#/, "");
    if (hex.length === 6) hex = "FF" + hex;
    if (!/^[0-9A-F]{8}$/.test(hex)) hex = "FFFFFF";
    return "0x" + hex;
  },
  "cb_set_configurable_window_title": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var title = "String.valueOf(" + (javaGenerator.valueToCode(block, "TITLE", JAVA_ORDER.ATOMIC) || '""') + ")";
    return "ctx.setSecondWindowTitle(" + id + ", " + title + ");\n";
  },
  "cb_close_configurable_window": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    return "ctx.closeSecondWindow(" + id + ");\n";
  },
  "cb_has_configurable_window": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    return "ctx.hasSecondWindow(" + id + ")";
  },
  "cb_set_configurable_window_screen": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var src = block.getFieldValue("ON") || "";
    var interval = javaGenerator.valueToCode(block, "INTERVAL", JAVA_ORDER.ATOMIC) || "10";
    return 'ctx.setSecondWindowSource(' + id + ', "' + src + '", (int)(' + interval + '));\n';
  },
  "cb_move_configurable_window": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var x = javaGenerator.valueToCode(block, "X", JAVA_ORDER.ATOMIC) || "0";
    var y = javaGenerator.valueToCode(block, "Y", JAVA_ORDER.ATOMIC) || "0";
    return "ctx.moveSecondWindow(" + id + ", (int)(" + x + "), (int)(" + y + "));\n";
  },
  "cb_move_configurable_window_by": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var dx = javaGenerator.valueToCode(block, "DX", JAVA_ORDER.ATOMIC) || "0";
    var dy = javaGenerator.valueToCode(block, "DY", JAVA_ORDER.ATOMIC) || "0";
    return "ctx.moveSecondWindowBy(" + id + ", (int)(" + dx + "), (int)(" + dy + "));\n";
  },
  "cb_scale_configurable_window": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var pct = javaGenerator.valueToCode(block, "PCT", JAVA_ORDER.ATOMIC) || "100";
    return "ctx.scaleSecondWindow(" + id + ", (int)(" + pct + "));\n";
  },
  "cb_suppress_render": function (block) {
    var target = block.getFieldValue("TARGET") || "MAIN";
    var on = (block.getFieldValue("ON") || "FALSE").toLowerCase() === "true";
    if (target === "WIN") {
      var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
      return "ctx.setSuppressWindow(" + id + ", " + on + ");\n";
    } else {
      return "ctx.setSuppressMainRender(" + on + ");\n";
    }
  },
  "cb_region_warp": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var warp = String(block.getFieldValue("WARP") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"').trim();
    return "ctx.setWindowRegionWarp(" + id + ", \"" + warp + "\");\n";
  },
  "cb_region_lasso": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var lasso = String(block.getFieldValue("LASSO") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"').trim();
    return "ctx.setWindowRegionLasso(" + id + ", \"" + lasso + "\");\n";
  },
  "cb_window_picture": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var file = String(block.getFieldValue("FILE") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"').trim();
    return "ctx.setWindowPicture(" + id + ", \"" + file + "\");\n";
  },
  "cb_window_video": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var file = String(block.getFieldValue("FILE") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"').trim();
    var loop = (block.getFieldValue("LOOP") || "TRUE") === "TRUE";
    return "ctx.setWindowVideo(" + id + ", \"" + file + "\", " + loop + ");\n";
  },
  "cb_window_taskbar_group": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var group = JSON.stringify(String(block.getFieldValue("GROUP") || "").trim());
    var icon = String(block.getFieldValue("ICON") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"').trim();
    return "ctx.setWindowTaskbarGroup(" + id + ", " + group + ", \"" + icon + "\");\n";
  },
  "cb_get_f3_text": function (block) {
    return "ctx.getF3Text()";
  },
  "cb_window_show_f3": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var on = (block.getFieldValue("ON") || "FALSE").toLowerCase() === "true";
    if (on) {
      // 开：主窗口 F3 隐藏 + 自动字号（-2=窗口高/12）+ 白字左上锚定
      return "ctx.setF3MainSuppressed(true);\n"
          + "ctx.setSecondWindowTextEx(" + id + ", ctx.getF3Text(), -2, 0, 0, 0xFFFFFFFF, -1, -1);\n";
    } else {
      // 关：恢复主窗口 F3 + 清空小窗口文字
      return "ctx.setF3MainSuppressed(false);\n"
          + "ctx.setSecondWindowText(" + id + ", \"\");\n";
    }
  },
  "cb_clear_configurable_window": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    return "ctx.clearSecondWindow(" + id + ");\n";
  },
  "cb_region_mirror": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var x = javaGenerator.valueToCode(block, "X", JAVA_ORDER.ATOMIC) || "0";
    var y = javaGenerator.valueToCode(block, "Y", JAVA_ORDER.ATOMIC) || "0";
    var w = javaGenerator.valueToCode(block, "W", JAVA_ORDER.ATOMIC) || "320";
    var h = javaGenerator.valueToCode(block, "H", JAVA_ORDER.ATOMIC) || "240";
    var interval = javaGenerator.valueToCode(block, "INTERVAL", JAVA_ORDER.ATOMIC) || "10";
    return "ctx.setWindowRegion(" + id + ", (int)(" + x + "), (int)(" + y + "), (int)(" + w + "), (int)(" + h + "), (int)(" + interval + "));\n";
  },
  "cb_region_effect": function (block) {    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";    var rot = block.getFieldValue("ROT") || "0";
    var mirror = block.getFieldValue("MIRROR") || "0";
    if (rot === "MANUAL") {
      var deg = javaGenerator.valueToCode(block, "DEG", JAVA_ORDER.ATOMIC) || "0";
      return "ctx.setWindowRegionEffectDeg(" + id + ", (float)(" + deg + "), (int)(" + mirror + "));\n";
    }
    return "ctx.setWindowRegionEffect(" + id + ", (int)(" + rot + "), (int)(" + mirror + "));\n";
  },
  "cb_window_effect": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var eff = block.getFieldValue("EFFECT") || "SCALE";
    if (eff === "SCALE") {
      var pct = javaGenerator.valueToCode(block, "VAL", JAVA_ORDER.ATOMIC) || "100";
      return "ctx.scaleSecondWindow(" + id + ", (int)(" + pct + "));\n";
    }
    if (eff === "ROT_MANUAL") {
      var deg = javaGenerator.valueToCode(block, "VAL", JAVA_ORDER.ATOMIC) || "0";
      return "ctx.setWindowRegionEffectDeg(" + id + ", (float)(" + deg + "), (int)(0));\n";
    }
    var rot = 0, mirror = 0;
    if (eff === "ROT90") rot = 1;
    else if (eff === "ROT180") rot = 2;
    else if (eff === "ROT270") rot = 3;
    else if (eff === "MIRROR_H") mirror = 1;
    else if (eff === "MIRROR_V") mirror = 2;
    return "ctx.setWindowRegionEffect(" + id + ", (int)(" + rot + "), (int)(" + mirror + "));\n";
  },
  "cb_custom_screen_mirror": function (block) {
    var id = "String.valueOf(" + (javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""') + ")";
    var name = JSON.stringify(String(block.getFieldValue("NAME") || ""));
    var interval = javaGenerator.valueToCode(block, "INTERVAL", JAVA_ORDER.ATOMIC) || "10";
    return "ctx.setWindowCustomScreen(" + id + ", " + name + ", (int)(" + interval + "));\n";
  },

  // ----- 命令（命令方块式）-----
  "cb_command": function (block) {
    var cmd = javaGenerator.valueToCode(block, "CMD", JAVA_ORDER.NONE) || '""';
    return "ctx.executeCommand(" + cmd + ");\n";
  },

  // ----- 命令积木（图形化 → 命令 → executeCommand）-----
  "cb_cmd_give": function (b) {
    var c = "give " + b.getFieldValue("TARGET") + " " + b.getFieldValue("ITEM") + " " + b.getFieldValue("COUNT");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_tp": function (b) {
    var c = "tp " + b.getFieldValue("TARGET") + " " + b.getFieldValue("X") + " " + b.getFieldValue("Y") + " " + b.getFieldValue("Z");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_say": function (b) {
    var c = "say " + b.getFieldValue("MSG");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_summon": function (b) {
    var c = "summon " + b.getFieldValue("ENTITY") + " " + b.getFieldValue("X") + " " + b.getFieldValue("Y") + " " + b.getFieldValue("Z");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_effect": function (b) {
    var c = "effect give " + b.getFieldValue("TARGET") + " " + b.getFieldValue("EFFECT") + " " + b.getFieldValue("DURATION") + " " + b.getFieldValue("AMP");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_setblock": function (b) {
    var c = "setblock " + b.getFieldValue("X") + " " + b.getFieldValue("Y") + " " + b.getFieldValue("Z") + " " + b.getFieldValue("BLOCK");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_fill": function (b) {
    var c = "fill " + b.getFieldValue("X1") + " " + b.getFieldValue("Y1") + " " + b.getFieldValue("Z1") + " " + b.getFieldValue("X2") + " " + b.getFieldValue("Y2") + " " + b.getFieldValue("Z2") + " " + b.getFieldValue("BLOCK");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_kill": function (b) {
    var c = "kill " + b.getFieldValue("TARGET");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_gamemode": function (b) {
    var c = "gamemode " + b.getFieldValue("MODE") + " " + b.getFieldValue("TARGET");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_time": function (b) {
    var c = "time set " + b.getFieldValue("TIME");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_weather": function (b) {
    var c = "weather " + b.getFieldValue("WEATHER");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  "cb_cmd_title": function (b) {
    var c = 'title ' + b.getFieldValue("TARGET") + ' title ' + JSON.stringify(b.getFieldValue("MSG"));
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  },
  // ===== 命令积木映射（EZCommand-blockly → 原生命令），最终都走 ctx.executeCommand =====
  "ez_type_player": function (b) {
    return [JSON.stringify(b.getFieldValue("NAME") || "@p"), JAVA_ORDER.ATOMIC];
  },
  "ez_type_uuid": function (b) {
    return [JSON.stringify(b.getFieldValue("UUID") || ""), JAVA_ORDER.ATOMIC];
  },
  "ez_type_selector": function (b) {
    var sel = String(b.getFieldValue("SEL") || "@s").replace("@", "");
    var cmd = "@" + sel + "[";
    var dist = ezField(b, "distance");
    if (dist) cmd += "distance=" + dist + ",";
    else {
      var rf = ezField(b, "range_from");
      if (rf) {
        var rt = ezField(b, "range_to");
        cmd += "distance=" + rf + ".." + rt + ",";
      }
    }
    var nm = ezField(b, "name");
    if (nm) cmd += "name=" + nm + ",";
    if (cmd.length === 3) cmd = cmd.substring(0, 2);
    else cmd = cmd.substring(0, cmd.length - 1) + "]";
    return [JSON.stringify(cmd), JAVA_ORDER.ATOMIC];
  },
  "ez_type_selector_adv": function (b) {
    var sel = b.getFieldValue("SEL") || "s";
    var dist = String(b.getFieldValue("DIST") || "").trim();
    var name = String(b.getFieldValue("NAME") || "").trim();
    var parts = [];
    if (dist) parts.push("distance=" + dist);
    if (name) parts.push("name=" + name);
    var s = "@" + sel + (parts.length ? "[" + parts.join(",") + "]" : "");
    return [JSON.stringify(s), JAVA_ORDER.ATOMIC];
  },
  "ez_type_pos": function (b) {
    var p = [b.getFieldValue("X"), b.getFieldValue("Y"), b.getFieldValue("Z")].join(" ");
    return [JSON.stringify(p), JAVA_ORDER.ATOMIC];
  },
  "ez_type_text": function (b) {
    return [JSON.stringify(b.getFieldValue("TEXT") || ""), JAVA_ORDER.ATOMIC];
  },
  "ez_type_number": function (b) {
    return [JSON.stringify(String(b.getFieldValue("NUM") || "").trim()), JAVA_ORDER.ATOMIC];
  },
  "ez_entity_effect": function (b) {
    var t = javaGenerator.valueToCode(b, "TARGET", JAVA_ORDER.NONE) || '"@s"';
    var c = '"effect " + ' + t
      + ' + " minecraft:' + b.getFieldValue("EFFECT") + ' "'
      + ' + ' + JSON.stringify(b.getFieldValue("SECONDS"))
      + ' + " " + ' + JSON.stringify(b.getFieldValue("AMPLIFIER"))
      + ' + "' + (b.getFieldValue("PARTICLE") === "FALSE" ? " true" : "") + '"';
    return 'ctx.executeCommand(' + c + ');\n';
  },
  "ez_world_weather": function (b) {
    return 'ctx.executeCommand("weather ' + b.getFieldValue("WEATHER") + '");\n';
  },
  "ez_world_tp_entity": function (b) {
    var f = javaGenerator.valueToCode(b, "FROM", JAVA_ORDER.NONE) || '"@s"';
    var t = javaGenerator.valueToCode(b, "TO", JAVA_ORDER.NONE) || '"@p"';
    return 'ctx.executeCommand("tp " + ' + f + ' + " " + ' + t + ');\n';
  },
  "ez_world_tp_pos": function (b) {
    var f = javaGenerator.valueToCode(b, "FROM", JAVA_ORDER.NONE) || '"@s"';
    var t = javaGenerator.valueToCode(b, "TO", JAVA_ORDER.NONE) || '"0 4 0"';
    var dir = b.direction || "KEEP_ORIGINAL";
    var extra = "";
    if (dir === "DEFINE_FACING") {
      var x = ezField(b, "direction_x"), y = ezField(b, "direction_y");
      if (x || y) extra = " " + x + " " + y;
    } else if (dir === "DEFINE_POS") {
      var p = javaGenerator.valueToCode(b, "POS", JAVA_ORDER.NONE);
      if (p) extra = " facing " + p;
    } else if (dir === "DEFINE_ENTITY") {
      var e = javaGenerator.valueToCode(b, "ENTITY", JAVA_ORDER.NONE);
      if (e) extra = " facing entity " + e;
    }
    return 'ctx.executeCommand("tp " + ' + f + ' + " " + ' + t + ' + ' + JSON.stringify(extra) + ');\n';
  },
  "ez_world_tp_pos_facing": function (b) {
    var f = javaGenerator.valueToCode(b, "FROM", JAVA_ORDER.NONE) || '"@s"';
    var t = javaGenerator.valueToCode(b, "TO", JAVA_ORDER.NONE) || '"0 4 0"';
    var face = b.getFieldValue("FACE");
    var fp = String(b.getFieldValue("FP") || "").trim();
    var extra = "";
    if (face === "ANGLES" && fp) extra = " " + fp;
    else if (face === "POS" && fp) extra = " facing " + fp;
    else if (face === "ENTITY" && fp) extra = " facing entity " + fp;
    return 'ctx.executeCommand("tp " + ' + f + ' + " " + ' + t + ' + ' + JSON.stringify(extra) + ');\n';
  },
  "ez_server_ban": function (b) {
    var p = javaGenerator.valueToCode(b, "PLAYER", JAVA_ORDER.NONE) || '"@p"';
    return 'ctx.executeCommand("ban " + ' + p + ');\n';
  },
  "ez_server_pardon": function (b) {
    var p = javaGenerator.valueToCode(b, "PLAYER", JAVA_ORDER.NONE) || '"@p"';
    return 'ctx.executeCommand("pardon " + ' + p + ');\n';
  },
  "ez_event_onfunction": function (b) {
    return "// /function " + (b.getFieldValue("NAME") || "test:test") + "\n";
  },
  "ez_type_selector_nomutator": function (b) {
    return [JSON.stringify("@" + (b.getFieldValue("SEL") || "s")), JAVA_ORDER.ATOMIC];
  },
  "ez_type_player_mode": function (b) {
    return "";
  },
  "ez_selector_root": function (b) { return ""; },
  "ez_selector_distance": function (b) { return ""; },
  "ez_selector_name": function (b) { return ""; },
  "ez_tp_direction": function (b) { return ""; },
  "cb_cmd_raw": function (b) {
    var c = b.getFieldValue("CMD");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  }
};

// ===== 编排积木：不生成 Java（由 buildTimeline() 组装 JSON），只有播放/停止入口生成调用 =====
var ORCH_BLOCK_TYPES = [
  "cb_orch_root", "cb_orch_window", "cb_orch_at", "cb_orch_show", "cb_orch_hide",
  "cb_orch_move", "cb_orch_resize", "cb_orch_seq", "cb_orch_keyframe", "cb_orch_seq_stop",
  "cb_orch_picture", "cb_orch_video", "cb_orch_text", "cb_orch_rich", "cb_orch_deco",
  "cb_orch_bg", "cb_orch_preload", "cb_orch_unload", "cb_orch_shake", "cb_orch_rotate",
  "cb_orch_raise", "cb_orch_zoom", "cb_orch_close", "cb_orch_audio", "cb_orch_audio_stop"
];
ORCH_BLOCK_TYPES.forEach(function (t) {
  javaGenerator.forBlock[t] = function () { return ""; };
});
javaGenerator.forBlock["cb_play_orchestration"] = function (block) {
  return "ctx.playOrchestration(" + cbKey(block, "FILE") + ");\n";
};
javaGenerator.forBlock["cb_stop_orchestration"] = function (block) {
  return "ctx.stopOrchestration();\n";
};

// ===== 编排积木 → 运行时 JSON =====
function orchPos(b, prefix) {
  var m = b.getFieldValue(prefix + "MODE");
  var v = Number(b.getFieldValue(prefix + "VAL")) || 0;
  return m === "mid" ? ["mid"] : [m, v];
}
function orchNum(b, n) { var v = b.getFieldValue(n); return v === null || v === undefined || v === "" ? 0 : Number(v); }
function orchStr(b, n) { var v = b.getFieldValue(n); return v === null || v === undefined ? "" : String(v); }
function orchBool(b, n) { return b.getFieldValue(n) === "TRUE" || b.getFieldValue(n) === true || b.getFieldValue(n) === "true"; }

function orchOp(b) {
  switch (b.type) {
    case "cb_orch_show": return { op: "show", w: orchStr(b, "W"),
      transition: b.getFieldValue("TRANS") === "none" ? { type: "none", dur: 0 }
        : (b.getFieldValue("TRANS") === "fade" ? { type: "fade", dur: 120, from: 1 } : { type: "fadeScale", dur: 120, from: 0.94 }) };
    case "cb_orch_hide": return { op: "hide", w: orchStr(b, "W"),
      transition: b.getFieldValue("TRANS") === "none" ? { type: "none", dur: 0 } : { type: "fade", dur: 100 } };
    case "cb_orch_move": return { op: "move", w: orchStr(b, "W"),
      pos: orchPos(b, "X").concat(orchPos(b, "Y")), dur: orchNum(b, "DUR"), ease: b.getFieldValue("EASE") };
    case "cb_orch_resize": return { op: "resize", w: orchStr(b, "W"), size: [orchNum(b, "W2"), orchNum(b, "H2")],
      anchor: b.getFieldValue("ANCHOR"), dur: orchNum(b, "DUR"), ease: "outCubic" };
    case "cb_orch_seq": return { op: "seq", w: orchStr(b, "W"), dir: orchStr(b, "DIR"),
      fps: orchNum(b, "FPS"), step: orchNum(b, "STEP"), loop: orchBool(b, "LOOP") };
    case "cb_orch_keyframe": return { op: "keyframe", w: orchStr(b, "W"), dir: orchStr(b, "DIR"), loop: orchBool(b, "LOOP") };
    case "cb_orch_seq_stop": return { op: "seqStop", w: orchStr(b, "W") };
    case "cb_orch_picture": return { op: "picture", w: orchStr(b, "W"), file: orchStr(b, "FILE") };
    case "cb_orch_video": return { op: "video", w: orchStr(b, "W"), file: orchStr(b, "FILE"), loop: orchBool(b, "LOOP") };
    case "cb_orch_text": return { op: "text", w: orchStr(b, "W"), text: orchStr(b, "TEXT"),
      size: orchNum(b, "SIZE"), color: orchStr(b, "COLOR"), align: b.getFieldValue("ALIGN"),
      spacing: orchNum(b, "SPACING"), x: orchNum(b, "X"), y: orchNum(b, "Y") };
    case "cb_orch_rich": return { op: "text", w: orchStr(b, "W"),
      rich: orchStr(b, "RICH").split("|").map(function (s) {
        var i = s.indexOf(":");
        return i < 0 ? [64, s] : [Number(s.slice(0, i)) || 64, s.slice(i + 1)];
      }), align: b.getFieldValue("ALIGN"), x: orchNum(b, "X"), y: orchNum(b, "Y"), spacing: orchNum(b, "SPACING") };
    case "cb_orch_deco": return { op: "deco", w: orchStr(b, "W"), shape: b.getFieldValue("SHAPE"),
      at: [orchNum(b, "X"), orchNum(b, "Y")], size: orchNum(b, "SIZE"),
      rot: orchNum(b, "ROT"), jitter: orchNum(b, "JITTER") };
    case "cb_orch_bg": return { op: "bg", w: orchStr(b, "W"), color: orchStr(b, "COLOR") };
    case "cb_orch_preload": return { op: "preload", w: orchStr(b, "W"), dir: orchStr(b, "DIR"), fps: orchNum(b, "FPS"), step: orchNum(b, "STEP"), loop: true };
    case "cb_orch_unload": return { op: "unload", w: orchStr(b, "W"), dir: orchStr(b, "DIR") };
    case "cb_orch_shake": return { op: "shake", w: orchStr(b, "W"), on: b.getFieldValue("ON") === "true",
      amp: orchNum(b, "AMP"), interval: orchNum(b, "INTERVAL") };
    case "cb_orch_rotate": return { op: "rotate", w: orchStr(b, "W"), degPerSec: orchNum(b, "DEG") };
    case "cb_orch_raise": return { op: "raise", w: orchStr(b, "W") };
    case "cb_orch_zoom": return { op: "zoomImage", w: orchStr(b, "W"), file: orchStr(b, "FILE"),
      size: [orchNum(b, "W2"), orchNum(b, "H2")], zoomDur: orchNum(b, "ZOOM"),
      fadeIn: orchNum(b, "FADEIN"), out: orchNum(b, "OUT") };
    case "cb_orch_close": return { op: "close", w: orchStr(b, "W") };
    case "cb_orch_audio": return { op: "audio", file: orchStr(b, "FILE"), volume: orchNum(b, "VOL") };
    case "cb_orch_audio_stop": return { op: "audioStop" };
    default: return null;
  }
}

/** 把当前工作区的编排积木编译成运行时 JSON；没有编排根块时返回 null。 */
function buildTimeline() {
  var root = null;
  ws.getTopBlocks(true).forEach(function (b) { if (b.type === "cb_orch_root" && !root) root = b; });
  if (!root) return null;
  var canvas = (root.getFieldValue("CANVAS") || "1920x1080").split("x");
  var json = {
    version: 1,
    fps: orchNum(root, "FPS") || 30,
    audio: orchStr(root, "AUDIO"),
    canvas: [Number(canvas[0]) || 1920, Number(canvas[1]) || 1080],
    windows: [],
    cues: []
  };
  var wb = root.getInputTargetBlock("WINS");
  while (wb) {
    if (wb.type === "cb_orch_window") {
      json.windows.push({
        id: orchStr(wb, "ID"),
        title: orchStr(wb, "TITLE"),
        size: [orchNum(wb, "W"), orchNum(wb, "H")],
        pos: orchPos(wb, "X").concat(orchPos(wb, "Y")),
        closable: wb.getFieldValue("CLOSABLE") === "TRUE",
        layer: 0
      });
    }
    wb = wb.getNextBlock();
  }
  var cb = root.getInputTargetBlock("CUES");
  while (cb) {
    if (cb.type === "cb_orch_at") {
      var ops = [];
      var ob = cb.getInputTargetBlock("DO");
      while (ob) {
        var o = orchOp(ob);
        if (o) ops.push(o);
        ob = ob.getNextBlock();
      }
      json.cues.push({ t: orchNum(cb, "T"), do: ops });
    }
    cb = cb.getNextBlock();
  }
  return json;
}

// ===== 二维数组初始化积木：行数 × 列数 直接填数字，自动生成方形网格（不再用齿轮加行）=====
// 行数和列数都是 field_input 数字，逻辑完全对称；改其中任意一个即重排网格，无需手动加行。
(function () {
  var proto = Blockly.Blocks['cb_array2d_init'];
  var origInit = proto.init;
  proto.init = function () {
    origInit.call(this);
    this.setInputsInline(true);
    this.rebuildShape_();
  };
  proto.rebuildShape_ = function () {
    // 1) 备份已连接的子块，加/删行列时别把填好的值弄丢
    var saved = {};
    for (var i = 0; i < this.inputList.length; i++) {
      var inp = this.inputList[i];
      if (inp.name && /^R\d+C\d+$/.test(inp.name)) {
        saved[inp.name] = inp.connection ? inp.connection.targetBlock() : null;
      }
    }
    // 2) 删掉所有旧格子输入（名字形如 R0C1）
    var names = Object.keys(saved);
    for (var j = 0; j < names.length; j++) this.removeInput(names[j]);

    // 3) 按「行数 × 列数」重建；行/列都限定 1~8
    var rows = parseInt(this.getFieldValue('ROWS'), 10);
    if (isNaN(rows) || rows < 1) rows = 1;
    if (rows > 8) rows = 8;
    var cols = parseInt(this.getFieldValue('COLS'), 10);
    if (isNaN(cols) || cols < 1) cols = 1;
    if (cols > 8) cols = 8;
    this.setInputsInline(true);             // 同一行的格子横向排，看起来像"表格"
    for (var r = 0; r < rows; r++) {
      for (var c = 0; c < cols; c++) {
        var name = 'R' + r + 'C' + c;
        var input = this.appendValueInput(name).setCheck('String');
        input.appendField(r === 0 && c === 0
            ? '第1行'
            : (c === 0 ? '第' + (r + 1) + '行' : ''));
        // 4) 把原来的内容接回去（块没被销毁才接，避免丢失）
        var old = saved[name];
        if (old && !old.disposed) {
          try { input.connection.connect(old.outputConnection); } catch (e) { /* 接不回就算了 */ }
        }
      }
    }
  };
  // 改「行数」或「列数」时自动同步网格（限定本积木的 ROWS/COLS 字段，避免递归）
  proto.onchange = function (e) {
    if (!this.rendered || this.isInFlyout) return;
    if (e.type !== 'change' || (e.name !== 'ROWS' && e.name !== 'COLS')) return;
    this.rebuildShape_();
  };
})();

// ===== 工具箱 =====
var toolbox = {
  "kind": "categoryToolbox",
  "contents": [
    { "kind": "category", "name": "[I/O] 输入/输出", "colour": 230, "contents": [
      { "kind": "block", "type": "cb_cin" },
      { "kind": "block", "type": "cb_cin_all" },
      { "kind": "block", "type": "cb_input_changed" },
      { "kind": "block", "type": "cb_value_changed" },
      { "kind": "block", "type": "cb_cout" },
      { "kind": "block", "type": "cb_cout_all" },
      { "kind": "block", "type": "cb_debug_inputs" }
    ]},
    { "kind": "category", "name": "[Exec] 执行/判断命令", "colour": 45, "contents": [
      { "kind": "block", "type": "cb_command" },
      { "kind": "block", "type": "cb_cmd_as" },
      { "kind": "block", "type": "cb_cmd_test" },
      { "kind": "block", "type": "cb_cmd_result" },
      { "kind": "block", "type": "cb_cmd_result_as" },
      { "kind": "block", "type": "cb_exec_if_block" },
      { "kind": "block", "type": "cb_exec_if_entity" },
      { "kind": "block", "type": "cb_exec_unless_entity" },
      { "kind": "block", "type": "cb_exec_if_items" },
      { "kind": "block", "type": "cb_exec_if_predicate" },
      { "kind": "block", "type": "cb_exec_as_at" },
      { "kind": "block", "type": "cb_exec_as" },
      { "kind": "block", "type": "cb_exec_at" },
      { "kind": "block", "type": "cb_exec_positioned" },
      { "kind": "block", "type": "cb_exec_store_result" },
      { "kind": "block", "type": "cb_exec_if_score" },
      { "kind": "block", "type": "cb_exec_if_array_value" },
      { "kind": "block", "type": "cb_exec_unless_array" },
      { "kind": "block", "type": "cb_array_contains" }
    ]},
    { "kind": "category", "name": "[Var] 变量", "colour": 330, "contents": [
      { "kind": "block", "type": "cb_var_decl" },
      { "kind": "block", "type": "cb_assign" },
      { "kind": "block", "type": "cb_var_get" },
      { "kind": "block", "type": "cb_cast" }
    ]},
    { "kind": "category", "name": "[Str] 字符串", "colour": 160, "contents": [
      { "kind": "block", "type": "cb_text" },
      { "kind": "block", "type": "cb_str_concat" },
      { "kind": "block", "type": "cb_str_length" },
      { "kind": "block", "type": "cb_str_substring" },
      { "kind": "block", "type": "cb_str_indexof" },
      { "kind": "block", "type": "cb_str_contains" },
      { "kind": "block", "type": "cb_str_equals" },
      { "kind": "block", "type": "cb_str_replace" },
      { "kind": "block", "type": "cb_str_trim" },
      { "kind": "block", "type": "cb_str_upper" },
      { "kind": "block", "type": "cb_str_lower" },
      { "kind": "block", "type": "cb_str_charat" },
      { "kind": "block", "type": "cb_num_to_str" },
      { "kind": "block", "type": "cb_str_to_num" }
    ]},
    { "kind": "category", "name": "[Logic] 逻辑/位运算", "colour": 210, "contents": [
      { "kind": "block", "type": "cb_negate" },
      { "kind": "block", "type": "logic_compare" },
      { "kind": "block", "type": "logic_operation" },
      { "kind": "block", "type": "cb_bitwise" },
      { "kind": "block", "type": "cb_modulo" },
      { "kind": "block", "type": "controls_if" },
      { "kind": "block", "type": "cb_ternary" }
    ]},
    { "kind": "category", "name": "[Loop] 循环/控制流", "colour": 120, "contents": [
      { "kind": "block", "type": "cb_for" },
      { "kind": "block", "type": "cb_while" },
      { "kind": "block", "type": "cb_loop_forever" },
      { "kind": "block", "type": "cb_do_while" },
      { "kind": "block", "type": "cb_every" },
      { "kind": "block", "type": "cb_sleep_ticks" },
      { "kind": "block", "type": "cb_sleep_sec" },
      { "kind": "block", "type": "cb_sleep_ms" },
      { "kind": "block", "type": "cb_break" },
      { "kind": "block", "type": "cb_continue" }
    ]},
    { "kind": "category", "name": "[Math] 数学", "colour": 230, "contents": [
      { "kind": "block", "type": "math_number" },
      { "kind": "block", "type": "math_arithmetic" },
      { "kind": "block", "type": "cb_math1" },
      { "kind": "block", "type": "cb_math2" },
      { "kind": "block", "type": "cb_math3" },
      { "kind": "block", "type": "cb_random" },
      { "kind": "block", "type": "cb_random_int" }
    ]},
    { "kind": "category", "name": "[State] 状态/计时", "colour": 290, "contents": [
      { "kind": "block", "type": "cb_state_get" },
      { "kind": "block", "type": "cb_state_set" },
      { "kind": "block", "type": "cb_tick" },
      { "kind": "block", "type": "cb_seconds" }
    ]},
    { "kind": "category", "name": "[Array1] 字符串数组", "colour": 330, "contents": [
      { "kind": "block", "type": "cb_array_add" },
      { "kind": "block", "type": "cb_array_add_once" },
      { "kind": "block", "type": "cb_array_remove" },
      { "kind": "block", "type": "cb_array_clear" },
      { "kind": "block", "type": "cb_array_size" },
      { "kind": "block", "type": "cb_array_get" },
      { "kind": "block", "type": "cb_array_find" },
      { "kind": "block", "type": "cb_array_join" },
      { "kind": "block", "type": "cb_set_string" },
      { "kind": "block", "type": "cb_get_string" }
    ]},
    { "kind": "category", "name": "[Array2] 二维数组(表格)", "colour": 330, "contents": [
      { "kind": "block", "type": "cb_array2d_init" },
      { "kind": "block", "type": "cb_array2d_set" },
      { "kind": "block", "type": "cb_array2d_get" },
      { "kind": "block", "type": "cb_array2d_rows" },
      { "kind": "block", "type": "cb_array2d_cols" },
      { "kind": "block", "type": "cb_array2d_find" },
      { "kind": "block", "type": "cb_array2d_row_join" },
      { "kind": "block", "type": "cb_array2d_clear" }
    ]},
    { "kind": "category", "name": "[Player] 玩家", "colour": 20, "contents": [
      { "kind": "block", "type": "cb_who_used" },
      { "kind": "block", "type": "cb_who_used_nearby" },
      { "kind": "block", "type": "cb_nearest_player" },
      { "kind": "block", "type": "cb_nearest_player_r" },
      { "kind": "block", "type": "cb_player_count" }
    ]},
    { "kind": "category", "name": "[Func] 自定义过程", "colour": 350, "contents": [
      { "kind": "block", "type": "cb_procedure_def" },
      { "kind": "block", "type": "cb_procedure_call" }
    ]},
    { "kind": "category", "name": "[Lib] 导入库 (~100个)", "colour": 60, "contents": [
      { "kind": "block", "type": "cb_import_preset" },
      { "kind": "block", "type": "cb_import_custom" }
    ]},
    { "kind": "category", "name": "[Chat] 控制台/聊天", "colour": 45, "contents": [
      { "kind": "block", "type": "cb_console_msg" },
      { "kind": "block", "type": "cb_console_click" },
      { "kind": "block", "type": "cb_console_sound" },
      { "kind": "block", "type": "cb_console_actionbar" },
      { "kind": "block", "type": "cb_console_title" }
    ]},
    { "kind": "category", "name": "[CMD] 命令积木", "colour": 45, "contents": [
      { "kind": "block", "type": "cb_cmd_give" },
      { "kind": "block", "type": "cb_cmd_tp" },
      { "kind": "block", "type": "cb_cmd_say" },
      { "kind": "block", "type": "cb_cmd_summon" },
      { "kind": "block", "type": "cb_cmd_effect" },
      { "kind": "block", "type": "cb_cmd_setblock" },
      { "kind": "block", "type": "cb_cmd_fill" },
      { "kind": "block", "type": "cb_cmd_kill" },
      { "kind": "block", "type": "cb_cmd_gamemode" },
      { "kind": "block", "type": "cb_cmd_time" },
      { "kind": "block", "type": "cb_cmd_weather" },
      { "kind": "block", "type": "cb_cmd_title" },
      { "kind": "block", "type": "cb_cmd_raw" },
      { "kind": "block", "type": "cb_get_score" },
      { "kind": "block", "type": "cb_set_score" },
      { "kind": "block", "type": "cb_add_score" }
    ]},
    { "kind": "category", "name": "[Audio] 音频", "colour": 260, "contents": [
      { "kind": "block", "type": "cb_audio_play" },
      { "kind": "block", "type": "cb_audio_stop_all" },
      { "kind": "block", "type": "cb_audio_stop_file" }
    ]},
    { "kind": "category", "name": "[Win] 小窗口配置", "colour": 330, "contents": [
      { "kind": "block", "type": "cb_create_configurable_window" },
      { "kind": "block", "type": "cb_resize_configurable_window" },
      { "kind": "block", "type": "cb_toggle_configurable_fullscreen" },
      { "kind": "block", "type": "cb_set_configurable_window_color" },
      { "kind": "block", "type": "cb_set_configurable_window_text" },
      { "kind": "block", "type": "cb_set_configurable_window_title" },
      { "kind": "block", "type": "cb_close_configurable_window" },
      { "kind": "block", "type": "cb_has_configurable_window" },
      { "kind": "block", "type": "cb_set_configurable_window_screen" },
      { "kind": "block", "type": "cb_clear_configurable_window" },
      { "kind": "block", "type": "cb_move_configurable_window" },
      { "kind": "block", "type": "cb_move_configurable_window_by" },
      { "kind": "block", "type": "cb_scale_configurable_window" },
      { "kind": "block", "type": "cb_window_effect" },
      { "kind": "block", "type": "cb_suppress_render" },
      { "kind": "block", "type": "cb_region_mirror" },
      { "kind": "block", "type": "cb_region_effect" },
      { "kind": "block", "type": "cb_region_warp" },
      { "kind": "block", "type": "cb_region_lasso" },
      { "kind": "block", "type": "cb_window_picture" },
      { "kind": "block", "type": "cb_window_video" },
      { "kind": "block", "type": "cb_window_taskbar_group" },
      { "kind": "block", "type": "cb_custom_screen_mirror" },
      { "kind": "block", "type": "cb_get_f3_text" },
      { "kind": "block", "type": "cb_window_show_f3" },
      { "kind": "block", "type": "cb_set_second_window_source" },
      { "kind": "block", "type": "cb_set_second_window_preset" }
    ]},
    { "kind": "category", "name": "[Orch] 多窗口编排", "colour": 30, "contents": [
      { "kind": "block", "type": "cb_orch_root" },
      { "kind": "block", "type": "cb_orch_window" },
      { "kind": "block", "type": "cb_orch_at" },
      { "kind": "block", "type": "cb_orch_show" },
      { "kind": "block", "type": "cb_orch_hide" },
      { "kind": "block", "type": "cb_orch_move" },
      { "kind": "block", "type": "cb_orch_resize" },
      { "kind": "block", "type": "cb_orch_seq" },
      { "kind": "block", "type": "cb_orch_keyframe" },
      { "kind": "block", "type": "cb_orch_seq_stop" },
      { "kind": "block", "type": "cb_orch_picture" },
      { "kind": "block", "type": "cb_orch_video" },
      { "kind": "block", "type": "cb_orch_text" },
      { "kind": "block", "type": "cb_orch_rich" },
      { "kind": "block", "type": "cb_orch_deco" },
      { "kind": "block", "type": "cb_orch_bg" },
      { "kind": "block", "type": "cb_orch_preload" },
      { "kind": "block", "type": "cb_orch_unload" },
      { "kind": "block", "type": "cb_orch_shake" },
      { "kind": "block", "type": "cb_orch_rotate" },
      { "kind": "block", "type": "cb_orch_raise" },
      { "kind": "block", "type": "cb_orch_zoom" },
      { "kind": "block", "type": "cb_orch_close" },
      { "kind": "block", "type": "cb_orch_audio" },
      { "kind": "block", "type": "cb_orch_audio_stop" },
      { "kind": "block", "type": "cb_play_orchestration" },
      { "kind": "block", "type": "cb_stop_orchestration" }
    ]}
  ]
};

// ===== 初始化工作区 =====
var ws = Blockly.inject("blockly", {
  toolbox: (function localizeToolbox(node) {
    // V3.41b 工具箱分类名多语言：递归替换 category.name（"cat.*" 词条，缺失回落 en→zh）
    if (node && typeof node === "object") {
      if (node.kind === "category" && typeof node.name === "string") {
        var map = {
          "[I/O] 输入/输出": "cat.io", "[Exec] 执行/判断命令": "cat.exec", "[Var] 变量": "cat.var",
          "[Str] 字符串": "cat.str", "[Logic] 逻辑/位运算": "cat.logic", "[Loop] 循环/控制流": "cat.loop",
          "[Math] 数学": "cat.math", "[State] 状态/计时": "cat.state", "[Array1] 字符串数组": "cat.arr1",
          "[Array2] 二维数组(表格)": "cat.arr2", "[Player] 玩家": "cat.player", "[Func] 自定义过程": "cat.func",
          "[Lib] 导入库 (~100个)": "cat.lib", "[Chat] 控制台/聊天": "cat.chat", "[CMD] 命令积木": "cat.cmd",
          "[Audio] 音频": "cat.audio", "[Win] 小窗口配置": "cat.win",
          "[EZ] 实体": "cat.ez_entity", "[EZ] 事件": "cat.ez_event", "[EZ] 服务器": "cat.ez_server",
          "[EZ] 类型": "cat.ez_type", "[EZ] 世界": "cat.ez_world"
        };
        var key = map[node.name];
        if (key) node.name = I18N.t(key);
      }
      if (node.contents) {
        for (var i = 0; i < node.contents.length; i++) localizeToolbox(node.contents[i]);
      }
    }
    return node;
  })(toolbox),
  grid: { spacing: 20, length: 3, colour: "#ccc", length: 3 },
  zoom: { controls: false, wheel: true, startScale: 1.0, maxScale: 2, minScale: 0.5 },
  scrollbars: true,
  move: { drag: true, wheel: false },
  trashcan: false
});

// 空白画布右键统一走自绘菜单（积木本体的右键菜单不受影响）
try { ws.showContextMenu = function () {}; } catch (e) {}

// 命令面板：独立工作区，工具箱只保留命令/流程相关分类（变量/字符串/逻辑积木代码画布已有，不重复）
var cmdToolbox = (function (src) {
  var keep = ["cat.exec", "cat.cmd", "cat.loop", "cat.math", "cat.state", "cat.player", "cat.func"]
    .map(function (k) { return I18N.t(k); });
  var out = { kind: "categoryToolbox", contents: [] };
  // 命令积木：EZCommand-blockly 全量映射，按原项目类别分 5 类
  var ezCats = [
    { key: "cat.ez_entity", colour: 230, blocks: ["ez_entity_effect"] },
    { key: "cat.ez_event", colour: 60, blocks: ["ez_event_onfunction"] },
    { key: "cat.ez_server", colour: 345, blocks: ["ez_server_ban", "ez_server_pardon"] },
    { key: "cat.ez_type", colour: 240, blocks: ["ez_type_player", "ez_type_uuid", "ez_type_selector",
      "ez_type_selector_adv", "ez_type_selector_nomutator", "ez_type_pos", "ez_type_text",
      "ez_type_number", "ez_type_player_mode"] },
    { key: "cat.ez_world", colour: 230, blocks: ["ez_world_weather", "ez_world_tp_entity",
      "ez_world_tp_pos", "ez_world_tp_pos_facing"] }
  ];
  ezCats.forEach(function (c) {
    out.contents.push({
      kind: "category", name: I18N.t(c.key), colour: c.colour,
      contents: c.blocks.map(function (t) { return { kind: "block", type: t }; })
    });
  });
  (src.contents || []).forEach(function (c) {
    if (c.kind === "category" && keep.indexOf(c.name) >= 0) {
      out.contents.push(JSON.parse(JSON.stringify(c)));
    }
  });
  return out;
})(toolbox);
var wsOptions = {
  grid: { spacing: 20, length: 3, colour: "#ccc" },
  zoom: { controls: false, wheel: true, startScale: 1.0, maxScale: 2, minScale: 0.5 },
  scrollbars: true,
  move: { drag: true, wheel: false },
  trashcan: false
};
var wsCmd = Blockly.inject("blocklyCmd", Object.assign({ toolbox: cmdToolbox }, wsOptions));
try { wsCmd.showContextMenu = function () {}; } catch (e) {}

function activeWs() {
  var stage = document.getElementById("stage");
  return stage && stage.classList.contains("mode-cmd") ? wsCmd : ws;
}

// 右下角画布视图工具（替换 Blockly 自带的灰色缩放按钮）
document.getElementById("zoomIn").onclick = function () { try { activeWs().zoomCenter(1); } catch (e) {} };
document.getElementById("zoomOut").onclick = function () { try { activeWs().zoomCenter(-1); } catch (e) {} };
document.getElementById("zoomFit").onclick = function () { try { activeWs().zoomToFit(); } catch (e) {} };

// 左侧工具箱宽度：拖拽调整、记忆，并在每次变化后重算画布度量
(function () {
  var stage = document.getElementById("stage");
  var grip = document.getElementById("toolboxGrip");
  if (!stage || !grip) return;
  var dragging = false, width = 188;

  function clamp(v) { return Math.max(140, Math.min(340, Math.round(v))); }

  function currentWidth() {
    var v = parseFloat(getComputedStyle(document.documentElement).getPropertyValue("--toolbox-w"));
    if (!v) {
      var tb = document.querySelector(".blocklyToolboxDiv");
      v = tb ? tb.getBoundingClientRect().width : 188;
    }
    return clamp(v);
  }

  function applyWidth(v) {
    width = clamp(v);
    document.documentElement.style.setProperty("--toolbox-w", width + "px");
    try {
      [ws, wsCmd].forEach(function (w) {
        var tb = w && w.getToolbox && w.getToolbox();
        if (tb && tb.position) tb.position();
      });
    } catch (e) {}
    resizeWorkspace();
  }

  grip.addEventListener("pointerdown", function (ev) {
    dragging = true;
    width = currentWidth();
    grip.classList.add("dragging");
    try { grip.setPointerCapture(ev.pointerId); } catch (e) {}
    ev.preventDefault();
  });
  grip.addEventListener("pointermove", function (ev) {
    if (!dragging) return;
    var r = stage.getBoundingClientRect();
    applyWidth(ev.clientX - r.left);
  });
  function endDrag() {
    if (!dragging) return;
    dragging = false;
    grip.classList.remove("dragging");
    try { localStorage.setItem("cb-toolbox-w", String(width)); } catch (e) {}
    setTimeout(resizeWorkspace, 0);
  }
  grip.addEventListener("pointerup", endDrag);
  grip.addEventListener("pointercancel", endDrag);

  // 顶栏换行、控制台开合、窗口缩放等任何尺寸变化都同步画布
  if (window.ResizeObserver) {
    var ro = new ResizeObserver(function () { resizeWorkspace(); });
    var host = document.getElementById("blockly");
    if (host) ro.observe(host);
  }
  applyWidth(currentWidth());
})();

// ===== AWA 彩蛋：点开「[Win] 小窗口配置」分类 =====
(function () {
  var lastFire = 0;
  function fireAwa() {
    var now = Date.now();
    if (now - lastFire < 2500) return;
    lastFire = now;
    fetch("/awa/prank").catch(function () {});
  }
  var evType = (Blockly.Events && (Blockly.Events.TOOLBOX_ITEM_SELECT || Blockly.Events.ToolboxItemSelect)) || "toolbox_item_select";
  ws.addChangeListener(function (ev) {
    if (!ev || ev.type !== evType) return;
    var name = ev.newItem || ev.newValue || "";
    if (String(name).indexOf("小窗口配置") >= 0) fireAwa();
  });
  // DOM 兜底：工具箱分类被点击
  setTimeout(function () {
    document.querySelectorAll(".blocklyToolboxCategory").forEach(function (el) {
      if ((el.textContent || "").indexOf("小窗口配置") >= 0) {
        el.addEventListener("click", fireAwa);
      }
    });
  }, 300);
})();

function currentId() {
  return new URLSearchParams(location.search).get("id") || "";
}

function setStatus(msg, err) {
  var s = document.getElementById("status");
  if (!s) return;
  var m = s.querySelector(".msg");
  if (m) m.textContent = msg;
  else s.textContent = msg;
  s.className = err ? "err" : "";
}

// 控制台：按行追加，报错行单独标记，支持「清除报错」与「清除控制台」两种独立操作
var CB_LOG = { lines: [], max: 400 };

function renderConsole() {
  var pre = document.getElementById("consoleText");
  if (!pre) return;
  var html = "";
  for (var i = 0; i < CB_LOG.lines.length; i++) {
    var l = CB_LOG.lines[i];
    var esc = String(l.text == null ? "" : l.text)
      .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
    html += '<span class="' + (l.kind === "err" ? "err" : "") + '">' + esc + "</span>\n";
  }
  pre.innerHTML = html;
  pre.scrollTop = pre.scrollHeight;
}

function showConsole(text, err) {
  var c = document.getElementById("console");
  if (c) c.style.display = "flex";
  CB_LOG.lines.push({ kind: err ? "err" : "info", text: text });
  while (CB_LOG.lines.length > CB_LOG.max) CB_LOG.lines.shift();
  renderConsole();
  resizeWorkspace();
}

function clearConsoleErrors() {
  CB_LOG.lines = CB_LOG.lines.filter(function (l) { return l.kind !== "err"; });
  renderConsole();
}

function clearConsoleAll() {
  CB_LOG.lines = [];
  renderConsole();
}

// 工作区尺寸同步：Blockly 不会自动跟随 flex 布局变化，必须手动 svgResize，
// 否则初始化/控制台开合后画布度量错乱，积木会全部堆到左上角。
function resizeWorkspace() {
  [ws, wsCmd].forEach(function (w) {
    try {
      if (w && Blockly.svgResize) Blockly.svgResize(w);
    } catch (e) {}
  });
}

/** 整块重绘（载入/导入）后让积木分批淡入；拖拽松手不会触发。 */
function playBlockFadeIn(ms) {
  var st = document.getElementById("stage");
  if (!st) return;
  st.classList.add("cb-anim");
  clearTimeout(playBlockFadeIn._t);
  playBlockFadeIn._t = setTimeout(function () { st.classList.remove("cb-anim"); }, ms || 1000);
}

window.addEventListener("resize", function () {
  resizeWorkspace();
  setTimeout(resizeWorkspace, 60);
});

/* V3.37：图标选择器——列出存档 res/icons/ 下的图片，点选后回调文件名 */
function showIconPicker(callback) {
  var picker = document.getElementById("iconPicker");
  var list = document.getElementById("iconList");
  picker.style.display = "flex";
  list.innerHTML = "<div class='icon-empty'>加载中…</div>";
  fetch("/api/icons").then(function (r) { return r.json(); }).then(function (icons) {
    list.innerHTML = "";
    if (!icons || icons.length === 0) {
      list.innerHTML = "<div class='icon-empty'>没有找到图标。<br>把 png/jpg 图片放进存档目录的 <b>res/icons/</b> 文件夹后<br>再点右键菜单刷新选择（文件命名如 map.png / heart.png）。</div>";
      return;
    }
    icons.forEach(function (ic) {
      var el = document.createElement("div");
      el.className = "icon-item";
      el.textContent = ic.name;
      el.title = ic.name;
      el.onclick = function () {
        picker.style.display = "none";
        if (callback) callback(ic.name);
      };
      list.appendChild(el);
    });
  }).catch(function (e) {
    list.innerHTML = "<div class='icon-empty'>图标列表加载失败： " + e + "</div>";
  });
}
document.getElementById("iconPickerClose").onclick = function () {
  document.getElementById("iconPicker").style.display = "none";
};

function seedDefault() {
  var cout = ws.newBlock("cb_cout");
  cout.setFieldValue("0", "CHANNEL");
  var cin = ws.newBlock("cb_cin");
  cin.setFieldValue("0", "CHANNEL");
  cout.getInput("VALUE").connection.connect(cin.outputConnection);
  // 把积木放到工作区中央偏左，避免和工具箱重叠
  cout.moveBy(80, 40);
  cin.moveBy(80, 40);
  ws.addTopBlock(cout);
  cout.initSvg(); cout.render();
}

// 合法 import
function sanitizeImport(s) {
  s = (s || "").trim();
  if (/^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)*(\.\*)?$/.test(s)) return s;
  return null;
}

// 合法 Java 标识符（过程名/参数名）
function sanitizeIdent(s) {
  s = (s || "").trim().replace(/[^A-Za-z0-9_\u4e00-\u9fff]/g, "_");
  if (!s) return null;
  if (/^[0-9]/.test(s)) s = "_" + s;
  return s;
}

// 遍历两个面板的所有积木（代码面板 + 命令面板）
function eachBlock(fn) {
  [ws, wsCmd].forEach(function (w) {
    try {
      if (w) w.getAllBlocks(false).forEach(fn);
    } catch (e) {}
  });
}

// 扫描收集 import
function collectImports() {
  var libs = [];
  eachBlock(function (b) {
    if (b.type === "cb_import_preset" || b.type === "cb_import_custom") {
      var lib = sanitizeImport(b.getFieldValue("LIB"));
      if (lib && libs.indexOf(lib) < 0) libs.push(lib);
    }
  });
  return libs;
}

// 扫描收集所有变量名 → 声明为类字段（解决 if/while 内定义后跨作用域找不到符号的问题）
function collectVarNames() {
  var names = [];
  eachBlock(function (b) {
    if (b.type === "cb_var_decl" || b.type === "cb_var_get" || b.type === "cb_assign") {
      var n = sanitizeIdent(b.getFieldValue("NAME"));
      if (n && names.indexOf(n) < 0) names.push(n);
    }
  });
  return names;
}

// 转义正则特殊字符
function escapeRegex(s) {
  return s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

// ===== 加载现有积木 =====
function loadExisting() {
  var id = currentId();
  if (!id) return;
  fetch("/load?id=" + encodeURIComponent(id)).then(function (r) {
    if (!r.ok) return null;
    try { return r.json(); } catch (e) { return null; }
  }).then(function (j) {
    // 命令面板：结构化 JSON（CB_<id>.cmdprog.json），与代码面板互不影响
    var cmdErr = "";
    if (j && j.cmd) {
      try {
        Blockly.serialization.workspaces.load(JSON.parse(j.cmd), wsCmd);
      } catch (e) {
        cmdErr = t("msg.cmdloadfail") + e.message;
      }
    }
    if (j && j.xml) {
      try {
        var dom = typeof Blockly.utils !== "undefined" && Blockly.utils.xml
          ? Blockly.utils.xml.textToDom(j.xml)
          : (new DOMParser()).parseFromString(j.xml, "text/xml");
        // 旧积木类型名映射到新名（积木重命名后兼容旧 .blocks 文件）
        var typeAliases = {
          "cb_suppress_main_render": "cb_suppress_render"
        };
        var blocks = dom.querySelectorAll("block");
        for (var i = 0; i < blocks.length; i++) {
          var oldType = blocks[i].getAttribute("type");
          if (oldType && typeAliases[oldType]) {
            blocks[i].setAttribute("type", typeAliases[oldType]);
          }
        }
        Blockly.Xml.domToWorkspace(dom, ws);
        playBlockFadeIn();
        setStatus(cmdErr || t("msg.loaded"), !!cmdErr);
        return;
      } catch (e) {
        // 已保存的积木文件损坏：提示错误并保留空白工作区，绝不再自动塞示例块
        setStatus(t("msg.loadfail") + e.message, true);
        return;
      }
    }
    // 已保存过程序（exists=true）但 xml 为空：尊重用户主动清空后的空工作区，不塞示例
    if (j && j.exists) {
      // V3.41c 源码模式识别：有 .java 无 .blocks（手写源码保存后）——标记并提示，
      // 防止用户随手点「保存并应用」用空白积木生成的代码覆盖手写源码
      if (j.code && j.code.trim().length > 0) {
        window.SOURCE_MODE = true;
        try { document.getElementById("sourceText").value = j.code; } catch (e3) {}
        setStatus(t("msg.srcmode.on"));
      }
      return;
    }
    // 仅「从未保存过」的全新程序才塞两个示例块
    seedDefault();
    playBlockFadeIn();
  }).catch(function () {
    // 加载请求失败：不塞示例，保留空白工作区
  });
}

// ===== 调色板：点击积木色块 → 原生取色器（本版 Blockly 无 field_colour）=====
function openColorPickerForBlock(block) {
  var picker = document.getElementById("cbNativeColorPicker");
  if (!picker || !block) return;
  var hex = (block.getFieldValue("CUSTOM_HEX") || "FF55AA").trim().toUpperCase().replace(/^#/, "");
  if (hex.length === 8) hex = hex.slice(2);
  if (!/^[0-9A-F]{6}$/.test(hex)) hex = "FF55AA";
  picker.value = "#" + hex;
  picker.onchange = function () {
    var v = picker.value.replace(/^#/, "").toUpperCase(); // 6 位 RRGGBB
    if (!/^[0-9A-F]{6}$/.test(v)) return;
    block.setFieldValue(v, "CUSTOM_HEX");
    var swatch = block.getField("COLOR_SWATCH");
    if (swatch && swatch.setValue) {
      var uri = "data:image/svg+xml,%3Csvg%20xmlns='http://www.w3.org/2000/svg'%20width='18'%20height='18'%3E%3Crect%20width='18'%20height='18'%20fill='%23" + v + "'%20stroke='%23000'/%3E%3C/svg%3E";
      swatch.setValue(uri);
    }
      if (typeof setStatus === "function") setStatus(t("msg.color.ok") + v);
  };
  // 调起原生取色对话框（Chromium 用 showPicker；兜底 click）
  try { if (picker.showPicker) { picker.showPicker(); return; } } catch (e) {}
  picker.click();
}

// 把生成代码里被标记的自定义过程抽成类级方法：
//   // PROC_DEF_START <名字> <参数|NONE>
//   <过程体>
//   // PROC_DEF_END
// 返回 { methods: 类级方法源码, calls: 去掉定义后的其余语句（放回 onTick） }
function extractProcedures(code) {
  var src = String(code == null ? "" : code).split("\n");
  var methods = [];
  var rest = [];
  var stack = []; // 栈式解析：过程允许嵌套，内层也各自提升为类级方法
  var startRe = /^\s*\/\/\s*PROC_DEF_START\s+(\S+)\s+(\S+)\s*$/;
  var endRe = /^\s*\/\/\s*PROC_DEF_END\s*$/;
  for (var i = 0; i < src.length; i++) {
    var line = src[i];
    var m = startRe.exec(line);
    if (m) {
      stack.push({ name: m[1], param: m[2], body: [] });
      continue;
    }
    if (endRe.test(line)) {
      var f = stack.pop();
      if (f) {
        var sig = (f.param === "NONE" || !f.param) ? "" : ("int " + f.param);
        methods.push(
          "    private void " + f.name + "(" + sig + ") {\n" +
          f.body.join("\n") + "\n" +
          "    }\n"
        );
      }
      continue;
    }
    if (stack.length) stack[stack.length - 1].body.push(line);
    else rest.push(line);
  }
  // 标记残缺（START 没有对应 END）：内容退回主流程，避免静默丢失语句
  while (stack.length) rest = rest.concat(stack.pop().body);
  return { methods: methods.join("\n"), calls: rest.join("\n") };
}

function save() {
  var id = currentId();
  if (!id) { setStatus(t("msg.noid.save"), true); return; }
  // V3.41c 源码模式保护：此方块当前是手写源码（无积木缓存），
  // 点「保存并应用」会把空/新积木生成的代码覆盖手写源码 —— 先确认
  if (window.SOURCE_MODE === true) {
    if (!confirm(t("msg.srcmode.confirm"))) return;
    window.SOURCE_MODE = false; // 用户确认用积木接管，后续不再拦
  }
  var code = javaGenerator.workspaceToCode(ws);
  // 命令面板的积木接在主程序之后，共用同一套生成器与执行逻辑
  try {
    var cmdCode = javaGenerator.workspaceToCode(wsCmd);
    if (cmdCode && cmdCode.trim()) code += "\n" + cmdCode;
  } catch (e) {}
  var imports = collectImports();
  var importLines = imports.map(function (l) { return "import " + l + ";"; }).join("\n");

  // 收集自定义过程定义，提取为独立方法
  var procedures = extractProcedures(code);

  // 收集所有变量名 → 声明为类字段（解决 if/while 内定义后跨作用域找不到符号）
  var varNames = collectVarNames();
  var varFields = varNames.map(function (n) { return "    private int " + n + ";"; }).join("\n");

  code = "import codeblockmod.api.CodeBlockProgram;\n" +
    "import codeblockmod.api.CodeContext;\n" +
    (importLines ? importLines + "\n" : "") +
    "public class CB_" + id + " implements CodeBlockProgram {\n" +
    "    private CodeContext ctx;\n" +
    "    private long tick;\n" +
    (varFields ? varFields + "\n" : "") +
    procedures.methods +
    "    public void onTick(CodeContext ctx, long tick) {\n" +
    "        this.ctx = ctx;\n" +
    "        this.tick = tick;\n" +
    procedures.calls +
    "    }\n}\n";

  var xml = "";
  try { xml = Blockly.Xml.domToText(Blockly.Xml.workspaceToDom(ws)); } catch (e) { xml = ""; }
  var cmdJson = "";
  try { cmdJson = JSON.stringify(Blockly.serialization.workspaces.save(wsCmd)); } catch (e) { cmdJson = ""; }
  // 编排积木同步编译出运行时 JSON（人可以直接改；改完再点保存会被积木覆盖）
  var timelineJson = "";
  try {
    var tl = buildTimeline();
    if (tl) timelineJson = JSON.stringify(tl, null, 2);
  } catch (e) { timelineJson = ""; }
  setStatus(t("msg.saving") + (imports.length ? t("msg.saving.imports") + imports.length + t("msg.saving.imports2") : ""));
  fetch("/save", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ id: id, ext: "java", code: code, xml: xml, cmd: cmdJson, timeline: timelineJson })
  }).then(function (r) {
    if (!r.ok) throw new Error("HTTP " + r.status);
    // 保存成功后自动编译（照抄「编译」按钮逻辑：id 走 query param）
    setStatus(t("msg.saved.compile"));
    return fetch("/compile?id=" + encodeURIComponent(id), { method: "POST" });
  }).then(function (r) {
    return r.json();
  }).then(function (j) {
    if (j.ok) {
      setStatus(t("msg.ok"));
      showConsole(j.output, false);
    } else {
      setStatus(t("msg.compilefail"), true);
      showConsole(j.output, true);
    }
    fetch("/close").catch(function () {});
  }).catch(function (e) {
    setStatus(t("msg.savefail") + e.message, true);
  });
};

document.getElementById("sourceClose").onclick = function () {
  document.getElementById("sourceOverlay").style.display = "none";
};

document.getElementById("sourceSave").onclick = function () {
  var id = currentId();
  if (!id) { alert("缺少方块 ID"); return; }
  var code = document.getElementById("sourceText").value;
  var xml = ""; // V3.41c：源码模式——积木 xml 明确传空，服务端删 .blocks，防止旧积木缓存回写覆盖手改源码
  try { xml = Blockly.Xml.domToText(Blockly.Xml.workspaceToDom(ws)); } catch (e) { xml = ""; }
  setStatus(t("msg.src.saving"));
  fetch("/save", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ id: id, ext: "java", code: code, xml: xml })
  }).then(function (r) {
    if (!r.ok) throw new Error("HTTP " + r.status);
    setStatus(t("msg.src.saved"));
    window.SOURCE_MODE = true; // V3.41c：进入源码模式（积木缓存已删）
    document.getElementById("sourceOverlay").style.display = "none";
    fetch("/close").catch(function () {});
  }).catch(function (e) {
    setStatus(t("msg.src.fail") + e.message, true);
  });
};

// 只编译：不重新生成代码，直接编译磁盘上已有的 .java（报错进控制台）
function compile() {
  var id = currentId();
  if (!id) { setStatus(t("msg.noid.compile"), true); return; }
  setStatus(t("msg.compiling"));
  fetch("/compile?id=" + encodeURIComponent(id), { method: "POST" })
    .then(function (r) { return r.json(); })
    .then(function (j) {
      if (j && j.ok) {
        setStatus(t("msg.ok"));
        showConsole(j.output, false);
      } else {
        setStatus(t("msg.compilefail"), true);
        showConsole((j && j.output) || t("msg.compilefail"), true);
      }
      fetch("/close").catch(function () {});
    })
    .catch(function (e) {
      setStatus(t("msg.compile.reqfail") + e.message, true);
    });
}

document.getElementById("save").onclick = save;
document.getElementById("compile").onclick = compile;
document.getElementById("clear").onclick = function () { activeWs().clear(); };

// ===== V3.41 语言切换器 + 静态文案绑定 =====
(function () {
  var sel = document.getElementById("langSel");
  if (sel) {
    I18N.langs.forEach(function (l) {
      var o = document.createElement("option");
      o.value = l[0];
      o.textContent = l[1];
      sel.appendChild(o);
    });
    sel.value = I18N.get();
    sel.onchange = function () {
      I18N.set(sel.value);
      // 语言换了 → 积木文案/tooltip 的 Msg 词条需要刷新；重建工作区代价大，
      // 采用轻量方案：写 URL 参数刷新页面（localStorage 已记忆选择）
      var u = new URL(location.href);
      u.searchParams.set("lang", sel.value);
      u.searchParams.set("id", currentId());
      location.href = u.toString();
    };
  }
  I18N.applyStatic();
})();
document.getElementById("openBrowser").onclick = function () {
  var id = currentId();
  if (id) fetch("/openBrowser?id=" + encodeURIComponent(id)).catch(function () {});
};
document.getElementById("openJava").onclick = function () {
  var id = currentId();
  if (id) fetch("/openJavaFile?id=" + encodeURIComponent(id)).catch(function () {});
};
  document.getElementById("openFolder").onclick = function () {
    fetch("/openFolder").catch(function () {});
  };
  document.getElementById("detectScreen").onclick = function () {
    // V3.35：检测全部界面类（类名+所属模组，配合「复刻界面」积木查类名），结果显示在控制台
    fetch("/api/screenInfo").then(function (r) { return r.text(); }).then(function (t) {
      showConsole(t, false);
    }).catch(function (e) {
      showConsole(t("detect.fail") + e, true);
    });
  };
  // 「检测窗口信息」：进入捕获状态 → 用户切到目标窗口 → 轮询取回信息打到控制台
  var windowProbeTimer = null;
  document.getElementById("windowProbe").onclick = function () {
    if (windowProbeTimer) { clearTimeout(windowProbeTimer); windowProbeTimer = null; }
    fetch("/api/windowInfo/start").then(function (r) { return r.json(); }).then(function (j) {
      if (j && j.state === "unsupported") {
        showConsole(t("wi.hint.fail") + (j.text || ""), true);
        return;
      }
      setStatus(t("wi.hint.waiting"));
      pollWindowProbe(0);
    }).catch(function (e) {
      showConsole(t("wi.hint.fail") + e, true);
    });
  };
  function pollWindowProbe(n) {
    if (n > 240) return; // 约 60 秒
    windowProbeTimer = setTimeout(function () {
      fetch("/api/windowInfo/status").then(function (r) { return r.json(); }).then(function (j) {
        if (j.state === "captured") {
          windowProbeTimer = null;
          showConsole(j.text || "", false);
          setStatus(t("wi.hint.captured"));
          return;
        }
        if (j.state === "timeout") {
          windowProbeTimer = null;
          setStatus(t("wi.hint.timeout"), true);
          return;
        }
        pollWindowProbe(n + 1);
      }).catch(function () { windowProbeTimer = null; });
    }, 250);
  }
  document.getElementById("regionSelect").onclick = function () {
    // V3.35：交互式框选——MC 窗口置前，微信式拖框+控制点+工具栏；完成后自动回填积木参数
    setStatus(t("rs.hint.start"));
    fetch("/regionSelect/start").then(function () {
      startRegionPoll(0);
    }).catch(function (e) {
      setStatus(t("rs.hint.fail") + e, true);
    });
  };
  var regionPollIdle = 0;
  function startRegionPoll() {
    regionPollIdle = 0;
    pollRegionStatus();
  }
  function pollRegionStatus() {
    fetch("/regionSelect/status").then(function (r) { return r.json(); }).then(function (j) {
      if (j.state === "selecting") {
        regionPollIdle = 0;
        setStatus(t("rs.hint.selecting"));
        setTimeout(pollRegionStatus, 250);
        return;
      }
      if (j.state === "done") {
        applyRegionResult(j);
        setStatus(t("rs.hint.done") + j.x + "," + j.y + " " + j.w + "x" + j.h
 + (j.warp || j.lasso ? "★" : ""));
        showConsole(t("rs.done.line1") + j.x + " Y=" + j.y + " 宽=" + j.w + " 高=" + j.h
          + t("rs.done.rot") + (j.rot * 90) + "° " + t("rs.done.mirror") + (j.mirror === 1 ? t("rs.done.mirror.l") : j.mirror === 2 ? t("rs.done.mirror.v") : t("rs.done.mirror.none"))
          + (j.warp ? t("rs.done.warp") + j.warp : "")
          + (j.lasso ? t("rs.done.lasso") + j.lasso : "")
          + t("rs.done.line2"), false);
        return;
      }
      if (j.state === "canceled") {
        setStatus(t("rs.hint.canceled"));
        return;
      }
      // idle：start 可能尚未生效，等几轮
      regionPollIdle++;
      if (regionPollIdle < 10) {
        setTimeout(pollRegionStatus, 300);
      } else {
        setStatus(t("rs.hint.notstarted"), true);
      }
    }).catch(function () {
      setTimeout(pollRegionStatus, 600);
    });
  }
  /** 给积木的数字 input 挂/改数字积木；已有非数字积木则不动它。 */
  function setNumInput(block, name, val) {
    try {
      var existing = block.getInputTargetBlock(name);
      if (existing) {
        if (existing.type === "math_number") {
          existing.setFieldValue(String(val), "NUM");
          return;
        }
        return; // 用户连了变量/公式——不覆盖
      }
      var nb = activeWs().newBlock("math_number");
      nb.setFieldValue(String(val), "NUM");
      var input = block.getInput(name);
      if (input && input.connection) {
        input.connection.connect(nb.outputConnection);
        if (nb.initSvg) nb.initSvg();
        if (nb.render) nb.render();
      } else {
        nb.dispose(false);
      }
    } catch (e) { console.error("setNumInput", e); }
  }
  /** 找积木：选中优先→第一个→null。 */
  function findBlock(type) {
    try {
      var sel = Blockly.getSelected ? Blockly.getSelected() : null;
      if (sel && (sel.type === type)) return sel;
      var all = activeWs().getAllBlocks(false);
      for (var i = 0; i < all.length; i++) {
        if (all[i].type === type) return all[i];
      }
    } catch (e) {}
    return null;
  }
  /** 框选结果回填积木：区域积木（X/Y/W/H）+ 效果积木（ROT/MIRROR）+ 扭曲积木（CSV，非空时）。 */
  function applyRegionResult(j) {
    var reg = findBlock("cb_region_mirror");
    if (!reg) {
      reg = activeWs().newBlock("cb_region_mirror");
      reg.moveBy(80, 40);
      if (reg.initSvg) reg.initSvg();
      if (reg.render) reg.render();
    }
    setNumInput(reg, "X", j.x);
    setNumInput(reg, "Y", j.y);
    setNumInput(reg, "W", j.w);
    setNumInput(reg, "H", j.h);
    if (j.rot > 0 || j.mirror > 0) {
      var eff = findBlock("cb_region_effect");
      if (!eff) {
        eff = activeWs().newBlock("cb_region_effect");
        // 尾部连接到区域积木后
        try {
          if (reg.nextConnection && eff.previousConnection) {
            reg.nextConnection.connect(eff.previousConnection);
          } else {
            eff.moveBy(120, 140);
          }
        } catch (e) { eff.moveBy(120, 140); }
        if (eff.initSvg) eff.initSvg();
        if (eff.render) eff.render();
      }
      eff.setFieldValue(String(j.rot), "ROT");
      eff.setFieldValue(String(j.mirror), "MIRROR");
    }
    if (j.warp) {
      var warp = findBlock("cb_region_warp");
      if (!warp) {
        warp = activeWs().newBlock("cb_region_warp");
        try {
          if (reg.nextConnection && warp.previousConnection) {
            // 链上可能已挂效果积木：附加到最末
            var tail = reg;
            while (tail.getNextBlock()) tail = tail.getNextBlock();
            tail.nextConnection.connect(warp.previousConnection);
          } else {
            warp.moveBy(120, 180);
          }
        } catch (e) { warp.moveBy(120, 180); }
        if (warp.initSvg) warp.initSvg();
        if (warp.render) warp.render();
      }
      warp.setFieldValue(String(j.warp), "WARP");
    }
    if (j.lasso) {
      var las = findBlock("cb_region_lasso");
      if (!las) {
        las = activeWs().newBlock("cb_region_lasso");
        try {
          if (reg.nextConnection && las.previousConnection) {
            var tail2 = reg;
            while (tail2.getNextBlock()) tail2 = tail2.getNextBlock();
            tail2.nextConnection.connect(las.previousConnection);
          } else {
            las.moveBy(120, 220);
          }
        } catch (e) { las.moveBy(120, 220); }
        if (las.initSvg) las.initSvg();
        if (las.render) las.render();
      }
      las.setFieldValue(String(j.lasso), "LASSO");
    }
  }
document.getElementById("renameBtn").onclick = function () {
  var oldId = currentId();
  var newName = document.getElementById("renameInput").value.trim();
  var msg = document.getElementById("renameMsg");
  if (!newName) { msg.textContent = t("msg.rename.empty"); return; }
  if (!/^[\w一-龥]+$/.test(newName)) { msg.textContent = t("msg.rename.bad"); return; }
  fetch("/rename?id=" + encodeURIComponent(oldId) + "&name=" + encodeURIComponent(newName))
    .then(function () { window.location.href = "/editor.html?id=" + encodeURIComponent(newName); })
    .catch(function () { msg.textContent = t("msg.rename.fail"); });
};
document.getElementById("consoleClose").onclick = function () {
  document.getElementById("console").style.display = "none";
  resizeWorkspace();
};

// 右 Shift+右键进入改名模式：显示改名框并预填当前名字
(function () {
  if (new URLSearchParams(location.search).get("rename")) {
    document.getElementById("renameBox").style.display = "block";
    document.getElementById("renameInput").value = currentId();
  }
})();

// ===== 「编辑源码」按钮：此前漏了绑定，按钮点了没反应 =====
document.getElementById("source").onclick = function () {
  var id = currentId();
  var ov = document.getElementById("sourceOverlay");
  var ta = document.getElementById("sourceText");
  ov.style.display = "flex";
  if (!id) { ta.value = ""; return; }
  fetch("/load?id=" + encodeURIComponent(id)).then(function (r) {
    return r.ok ? r.json() : null;
  }).then(function (j) {
    ta.value = (j && j.code) ? j.code : "";
  }).catch(function () {});
};

// ===== 控制台：清除报错 / 清除控制台 / 高度拖拽（记住高度）=====
document.getElementById("consoleClearErr").onclick = function () { clearConsoleErrors(); };
document.getElementById("consoleClearAll").onclick = function () { clearConsoleAll(); };

(function () {
  var KEY = "cb-console-h";
  var panel = document.getElementById("console");
  var grip = document.getElementById("consoleResizer");
  if (!panel || !grip) return;
  try {
    var saved = parseFloat(localStorage.getItem(KEY));
    // 脏值兜底：限制在 90px ~ 窗口高度 75%，否则会把画布挤成 0 高
    if (saved > 0) {
      saved = Math.max(90, Math.min(window.innerHeight * 0.75, saved));
      panel.style.height = Math.round(saved) + "px";
    }
  } catch (e) {}
  var dragging = false, startY = 0, startH = 0;
  grip.addEventListener("pointerdown", function (ev) {
    dragging = true;
    startY = ev.clientY;
    startH = panel.getBoundingClientRect().height;
    try { grip.setPointerCapture(ev.pointerId); } catch (e) {}
    ev.preventDefault();
  });
  grip.addEventListener("pointermove", function (ev) {
    if (!dragging) return;
    var h = startH - (ev.clientY - startY);
    h = Math.max(90, Math.min(window.innerHeight * 0.75, h));
    panel.style.height = Math.round(h) + "px";
    resizeWorkspace();
  });
  function endDrag(ev) {
    if (!dragging) return;
    dragging = false;
    try { localStorage.setItem(KEY, String(Math.round(panel.getBoundingClientRect().height))); } catch (e) {}
    resizeWorkspace();
  }
  grip.addEventListener("pointerup", endDrag);
  grip.addEventListener("pointercancel", endDrag);
})();

// ===== 亮色/暗色切换（localStorage 记忆）=====
(function () {
  var root = document.documentElement;
  var btn = document.getElementById("modeToggle");
  if (!btn) return;
  function apply(mode) {
    root.setAttribute("data-mode", mode);
    try { localStorage.setItem("cb-mode", mode); } catch (e) {}
    btn.setAttribute("aria-pressed", mode === "light" ? "true" : "false");
    btn.title = mode === "light" ? "当前亮色，点击切换暗色" : "当前暗色，点击切换亮色";
    resizeWorkspace();
  }
  btn.onclick = function () {
    apply(root.getAttribute("data-mode") === "light" ? "dark" : "light");
  };
  apply(root.getAttribute("data-mode") === "light" ? "light" : "dark");
})();

// ===== 主题切换（localStorage 记忆）=====
(function () {
  var root = document.documentElement;
  var group = document.getElementById("themeSwitch");
  if (!group) return;
  var buttons = group.querySelectorAll(".theme-btn");
  function apply(name) {
    root.setAttribute("data-theme", name);
    try { localStorage.setItem("cb-theme", name); } catch (e) {}
    // V3.42：切主题时也保存当前亮/暗模式（防止换主题后模式丢失）
    try { localStorage.setItem("cb-mode", root.getAttribute("data-mode") || "dark"); } catch (e2) {}
    for (var i = 0; i < buttons.length; i++) {
      buttons[i].setAttribute("aria-pressed", buttons[i].getAttribute("data-theme") === name ? "true" : "false");
    }
    resizeWorkspace();
  }
  for (var i = 0; i < buttons.length; i++) {
    (function (btn) {
      btn.onclick = function () { apply(btn.getAttribute("data-theme")); };
    })(buttons[i]);
  }
  apply(root.getAttribute("data-theme") || "glass");
})();

// ===== 全局自绘右键菜单 =====
(function () {
  var menu = document.createElement("div");
  menu.id = "ctxMenu";
  menu.setAttribute("role", "menu");
  menu.tabIndex = -1;
  document.body.appendChild(menu);

  var itemEls = [], active = -1, isOpen = false;

  function close() {
    if (!isOpen) return;
    isOpen = false; active = -1; itemEls = [];
    menu.classList.remove("open");
    menu.innerHTML = "";
  }

  function setActive(i) {
    active = i;
    for (var k = 0; k < itemEls.length; k++) itemEls[k].classList.toggle("active", k === i);
  }

  function enabledIndexes() {
    var out = [];
    for (var k = 0; k < itemEls.length; k++) {
      if (itemEls[k].getAttribute("data-disabled") !== "true") out.push(k);
    }
    return out;
  }

  function move(dir) {
    var idx = enabledIndexes();
    if (!idx.length) return;
    var pos = idx.indexOf(active);
    var next = pos < 0 ? (dir > 0 ? idx[0] : idx[idx.length - 1])
                       : idx[(pos + dir + idx.length) % idx.length];
    setActive(next);
  }

  function addItem(label, hint, fn, disabled) {
    var el = document.createElement("div");
    el.className = "ctx-item";
    el.setAttribute("role", "menuitem");
    var s = document.createElement("span");
    s.className = "lbl"; s.textContent = label;
    el.appendChild(s);
    if (hint) {
      var h = document.createElement("span");
      h.className = "sc"; h.textContent = hint;
      el.appendChild(h);
    }
    if (disabled) el.setAttribute("data-disabled", "true");
    el.addEventListener("mouseenter", function () { setActive(itemEls.indexOf(el)); });
    el.addEventListener("click", function () {
      if (el.getAttribute("data-disabled") === "true") return;
      close();
      try { fn(); } catch (e) {}
    });
    menu.appendChild(el);
    itemEls.push(el);
    return el;
  }

  function addSep() {
    var d = document.createElement("div");
    d.className = "ctx-sep";
    menu.appendChild(d);
  }

  function legacyCopy(txt) {
    try {
      var ta = document.createElement("textarea");
      ta.value = txt;
      ta.style.cssText = "position:fixed;left:-9999px;top:-9999px;opacity:0";
      document.body.appendChild(ta);
      ta.select();
      document.execCommand("copy");
      document.body.removeChild(ta);
    } catch (e) {}
  }

  function copyText(txt) {
    if (!txt) return;
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(txt).catch(function () { legacyCopy(txt); });
    } else legacyCopy(txt);
  }

  function readClipboard(cb) {
    if (navigator.clipboard && navigator.clipboard.readText) {
      navigator.clipboard.readText().then(function (txt) { cb(txt || ""); }, function () { cb(""); });
    } else cb("");
  }

  function editableOf(el) {
    if (!el || !el.closest) return null;
    var e = el.closest("input, textarea");
    if (e && !e.disabled && !e.readOnly) {
      var tp = (e.getAttribute("type") || "text").toLowerCase();
      if (e.tagName === "TEXTAREA" || tp === "text" || tp === "search" || tp === "url" || tp === "number") return e;
      return null;
    }
    return el.closest("[contenteditable=''], [contenteditable='true']");
  }

  function selectionText(editable) {
    if (editable && editable.tagName !== "DIV") {
      try {
        if (editable.selectionStart !== editable.selectionEnd) {
          return editable.value.slice(editable.selectionStart, editable.selectionEnd);
        }
      } catch (e) {}
      return "";
    }
    try { return String(window.getSelection().toString()); } catch (e) { return ""; }
  }

  function replaceEditableSelection(editable, txt) {
    if (editable.tagName === "DIV") {
      editable.focus();
      try { document.execCommand("insertText", false, txt); } catch (e) {}
      return;
    }
    var s = editable.selectionStart == null ? editable.value.length : editable.selectionStart;
    var e2 = editable.selectionEnd == null ? s : editable.selectionEnd;
    editable.value = editable.value.slice(0, s) + txt + editable.value.slice(e2);
    var pos = s + txt.length;
    try { editable.selectionStart = editable.selectionEnd = pos; } catch (e) {}
    editable.dispatchEvent(new Event("input", { bubbles: true }));
  }

  function deleteEditableSelection(editable) {
    if (editable.tagName === "DIV") {
      editable.focus();
      try { document.execCommand("delete"); } catch (e) {}
      return;
    }
    replaceEditableSelection(editable, "");
  }

  function pasteInto(editable) {
    editable.focus();
    readClipboard(function (txt) {
      if (txt) replaceEditableSelection(editable, txt);
    });
  }

  function selectAllIn(editable) {
    editable.focus();
    if (editable.tagName === "DIV") {
      try {
        var r = document.createRange();
        r.selectNodeContents(editable);
        var s = window.getSelection();
        s.removeAllRanges();
        s.addRange(r);
      } catch (e) {}
    } else {
      try { editable.select(); } catch (e) {}
    }
  }

  function selectedBlock() {
    var b = (Blockly.getSelected && Blockly.getSelected()) || Blockly.selected;
    return b && b.workspace === activeWs() ? b : null;
  }

  function duplicateSelected() {
    var b = selectedBlock();
    if (!b || !Blockly.serialization) return;
    var state = Blockly.serialization.blocks.save(b);
    if (!state) return;
    delete state.id;
    try {
      var xy = b.getRelativeToSurfaceXY ? b.getRelativeToSurfaceXY() : { x: 0, y: 0 };
      state.x = xy.x + 24;
      state.y = xy.y + 24;
    } catch (e) {}
    Blockly.serialization.blocks.append(state, activeWs());
  }

  function build(ev) {
    menu.innerHTML = "";
    itemEls = [];
    active = -1;

    var target = ev.target;
    var editable = editableOf(target);
    var link = target.closest ? target.closest("a[href]") : null;
    var sel = selectionText(editable);
    var inWorkspace = target.closest ? !!target.closest(".blocklyWorkspace") : false;
    if (editable) inWorkspace = false;
    var any = false;

    if (link) {
      addItem(t("ctx2.copyLink"), "", function () { copyText(link.href); });
      any = true;
    }

    if (editable) {
      if (any) addSep();
      addItem(t("ctx2.copy"), "Ctrl+C", function () { copyText(sel); }, !sel);
      addItem(t("ctx2.cut"), "Ctrl+X", function () {
        copyText(sel);
        deleteEditableSelection(editable);
      }, !sel);
      var pasteEl = addItem(t("ctx2.paste"), "Ctrl+V", function () { pasteInto(editable); }, true);
      addItem(t("ctx2.selectAll"), "Ctrl+A", function () { selectAllIn(editable); });
      readClipboard(function (txt) {
        if (txt && itemEls.indexOf(pasteEl) >= 0) pasteEl.removeAttribute("data-disabled");
      });
      any = true;
    } else if (sel) {
      if (any) addSep();
      addItem(t("ctx2.copy"), "Ctrl+C", function () { copyText(sel); });
      any = true;
    }

    if (inWorkspace) {
      if (any) addSep();
      var block = selectedBlock();
      addItem(t("ctx2.blockCopy"), "", duplicateSelected, !block);
      addItem(t("ctx2.blockDelete"), "", function () {
        var b = selectedBlock();
        if (b) b.dispose(true);
      }, !block);
      addItem(t("ctx2.blockClean"), "", function () { activeWs().cleanUp(); });
      any = true;
    }

    if (any) addSep();
    addItem(t("ctx2.refresh"), "F5", function () { location.reload(); });
    var hasLog = false;
    try {
      var log = document.getElementById("consoleText");
      hasLog = !!(log && log.textContent.trim().length);
    } catch (e) {}
    addItem(t("ctx2.clearConsole"), "", function () {
      if (typeof clearConsoleAll === "function") clearConsoleAll();
    }, !hasLog);
  }

  function show(ev) {
    build(ev);
    isOpen = true;
    menu.classList.add("open");
    menu.style.left = "0px";
    menu.style.top = "0px";
    var r = menu.getBoundingClientRect();
    var x = ev.clientX, y = ev.clientY;
    if (x + r.width > window.innerWidth - 8) x = Math.max(8, x - r.width);
    if (y + r.height > window.innerHeight - 8) y = Math.max(8, y - r.height);
    menu.style.left = Math.round(x) + "px";
    menu.style.top = Math.round(y) + "px";
    menu.focus();
  }

  document.addEventListener("keydown", function (ev) {
    if (!isOpen) return;
    if (ev.key === "Escape") { ev.preventDefault(); close(); return; }
    if (ev.key === "ArrowDown") { ev.preventDefault(); move(1); return; }
    if (ev.key === "ArrowUp") { ev.preventDefault(); move(-1); return; }
    if (ev.key === "Enter" || ev.key === " ") {
      ev.preventDefault();
      if (active >= 0 && itemEls[active]) itemEls[active].click();
    }
  }, true);
  document.addEventListener("pointerdown", function (ev) {
    if (isOpen && !menu.contains(ev.target)) close();
  }, true);
  document.addEventListener("scroll", function () { if (isOpen) close(); }, true);
  window.addEventListener("resize", function () { if (isOpen) close(); });
  window.addEventListener("blur", function () { if (isOpen) close(); });

  document.addEventListener("contextmenu", function (ev) {
    var el = ev.target;
    if (el.closest && el.closest("#ctxMenu")) { ev.preventDefault(); return; }
    // 积木里的输入框（Blockly 挂在 widgetDiv 内）优先走文本菜单
    var inField = el.closest && el.closest("input, textarea, [contenteditable=''], [contenteditable='true']");
    // Blockly 自己的菜单/弹层（不含积木输入框）不接管
    if (!inField && el.closest && el.closest(".blocklyWidgetDiv, .blocklyDropDownDiv, .blocklyContextMenu")) return;
    // 积木本体（不含积木里的输入框）交给 Blockly 原生菜单
    if (!inField && el.closest && el.closest(".blocklyDraggable")) return;
    ev.preventDefault();
    close();
    show(ev);
  });
})();

// ===== 双面板模式切换（记忆）=====
(function () {
  var stage = document.getElementById("stage");
  var title = document.getElementById("editorTitle");
  var btns = Array.prototype.slice.call(document.querySelectorAll("#modeSwitch .mode-btn"));
  var KEY = "cb-editor-mode";

  function apply(mode, remember) {
    var cmd = mode === "cmd";
    stage.classList.toggle("mode-cmd", cmd);
    btns.forEach(function (b) {
      var on = b.getAttribute("data-mode") === mode;
      b.classList.toggle("active", on);
      b.setAttribute("aria-pressed", on ? "true" : "false");
      b.textContent = t("mode." + b.getAttribute("data-mode"));
    });
    title.textContent = cmd ? t("mode.cmdTitle") : t("mode.blockTitle");
    if (remember) {
      try { localStorage.setItem(KEY, mode); } catch (e) {}
    }
    try { Blockly.hideChaff(); } catch (e) {}
    try { Blockly.setMainWorkspace(activeWs()); } catch (e) {}
    resizeWorkspace();
    playBlockFadeIn(560);
    setTimeout(resizeWorkspace, 340);
  }

  btns.forEach(function (b) {
    b.onclick = function () { apply(b.getAttribute("data-mode"), true); };
  });
  title.addEventListener("click", function () {
    apply(stage.classList.contains("mode-cmd") ? "block" : "cmd", true);
  });

  var saved = "block";
  try { saved = localStorage.getItem(KEY) || "block"; } catch (e) {}
  apply(saved === "cmd" ? "cmd" : "block", false);
})();

// ===== 程序 JSON 导出 / 导入 =====
(function () {
  function snapshot(w) {
    if (!w || !Blockly.serialization) return null;
    try { return Blockly.serialization.workspaces.save(w); } catch (e) { return null; }
  }

  function buildPayload() {
    var stage = document.getElementById("stage");
    return {
      format: "codeblock.program",
      version: 1,
      meta: {
        name: currentId(),
        editor: stage && stage.classList.contains("mode-cmd") ? "cmd" : "block",
        savedAt: new Date().toISOString()
      },
      config: { ext: "java" },
      workspace: snapshot(ws),
      commandWorkspace: snapshot(wsCmd)
    };
  }

  document.getElementById("exportJson").onclick = function () {
    var id = currentId();
    if (!id) { setStatus(t("json.no.id"), true); return; }
    var payload = buildPayload();
    if (!payload.workspace) { setStatus(t("json.export.fail") + "workspace", true); return; }
    var text = JSON.stringify(payload, null, 2);
    try {
      var blob = new Blob([text], { type: "application/json" });
      var a = document.createElement("a");
      a.href = URL.createObjectURL(blob);
      a.download = "CB_" + id + ".program.json";
      document.body.appendChild(a);
      a.click();
      setTimeout(function () {
        URL.revokeObjectURL(a.href);
        if (a.parentNode) a.parentNode.removeChild(a);
      }, 0);
      setStatus(t("json.export.ok"));
    } catch (e) {
      setStatus(t("json.export.fail") + e.message, true);
    }
  };

  function lineColOf(text, pos) {
    var line = 1, col = 1;
    for (var i = 0; i < pos && i < text.length; i++) {
      if (text.charAt(i) === "\n") { line++; col = 1; } else { col++; }
    }
    return t("json.pos").replace("%1", line).replace("%2", col);
  }

  function validate(o) {
    if (!o || typeof o !== "object" || Array.isArray(o)) return "root";
    if (o.format !== "codeblock.program") return "format";
    if (typeof o.version !== "number" || o.version !== 1) return "version";
    if (!o.workspace || typeof o.workspace !== "object") return "workspace";
    if (o.commandWorkspace != null && typeof o.commandWorkspace !== "object") return "commandWorkspace";
    return null;
  }

  // 先载入临时工作区做一次完整校验，任何不认识的积木都会在这里抛错
  function dryLoad(data) {
    var tmp = new Blockly.Workspace();
    try {
      Blockly.serialization.workspaces.load(data, tmp);
    } finally {
      try { tmp.dispose(); } catch (e) {}
    }
  }

  var fileInput = document.getElementById("jsonFile");
  document.getElementById("importJson").onclick = function () {
    fileInput.value = "";
    fileInput.click();
  };
  fileInput.onchange = function () {
    var f = fileInput.files && fileInput.files[0];
    if (!f) return;
    var reader = new FileReader();
    reader.onload = function () {
      var text = String(reader.result || "");
      var data;
      try {
        data = JSON.parse(text);
      } catch (e) {
        var m = /position (\d+)/.exec(e.message);
        setStatus(t("json.parse.fail") + (m ? lineColOf(text, Number(m[1])) : "") + " — " + e.message, true);
        return;
      }
      var bad = validate(data);
      if (bad) { setStatus(t("json.validate.fail") + bad, true); return; }
      try {
        dryLoad(data.workspace);
        if (data.commandWorkspace) dryLoad(data.commandWorkspace);
      } catch (e) {
        setStatus(t("json.dry.fail") + e.message, true);
        return;
      }
      // 导入前先留底：中途抛错时整体回滚，绝不留下「一半新一半旧」的工作区
      var prevMain = snapshot(ws), prevCmd = snapshot(wsCmd);
      try {
        ws.clear();
        Blockly.serialization.workspaces.load(data.workspace, ws);
        // 命令面板必须一起清空：旧文件没有 commandWorkspace 时不能残留上一份命令积木
        wsCmd.clear();
        if (data.commandWorkspace) {
          Blockly.serialization.workspaces.load(data.commandWorkspace, wsCmd);
        }
      } catch (e) {
        try {
          ws.clear();
          if (prevMain) Blockly.serialization.workspaces.load(prevMain, ws);
          wsCmd.clear();
          if (prevCmd) Blockly.serialization.workspaces.load(prevCmd, wsCmd);
        } catch (e2) {}
        setStatus(t("json.import.fail") + e.message, true);
        return;
      }
      try { Blockly.setMainWorkspace(activeWs()); } catch (e) {}
      setStatus(t("json.import.ok"));
      resizeWorkspace();
      playBlockFadeIn();
    };
    reader.onerror = function () { setStatus(t("json.import.fail") + String(reader.error), true); };
    reader.readAsText(f, "utf-8");
  };

  var helpOverlay = document.getElementById("jsonHelpOverlay");
  document.getElementById("jsonHelp").onclick = function () {
    document.getElementById("jsonHelpTitle").textContent = t("json.help.title");
    document.getElementById("jsonHelpBody").textContent = t("json.help.body");
    helpOverlay.style.display = "flex";
  };
  document.getElementById("jsonHelpClose").onclick = function () { helpOverlay.style.display = "none"; };
  helpOverlay.addEventListener("click", function (ev) {
    if (ev.target === helpOverlay) helpOverlay.style.display = "none";
  });

  // 按钮提示文案同样走多语言（语言切换会整页刷新，这里只需初始化一次）
  try {
    document.getElementById("exportJson").title = t("json.tip.export");
    document.getElementById("importJson").title = t("json.tip.import");
    document.getElementById("jsonHelp").title = t("json.tip.help");
  } catch (e) {}
})();

loadExisting();
  setStatus(t("msg.ready") + (currentId() || "?") + t("msg.ready.end"));
  // 布局稳定后同步一次画布尺寸（积木不再堆到左上角）
  resizeWorkspace();
  setTimeout(resizeWorkspace, 120);
  setTimeout(resizeWorkspace, 400);
