
console.log("[CodeBlock Editor v2.5] 鍙橀噺浣滅敤鍩熶慨澶?杩囩▼鍙€夊弬鏁?缂撳瓨娓呴櫎");
// ===== 閿洏瀹夊叏缃?+ IME 鍏滃簳 + 鍓创鏉?=====
(function() {
  // 妫€鏌ョ洰鏍囨槸鍚︽槸 Blockly 杈撳叆妗?
  function isBlocklyInput(el) {
    if (!el) return false;
    var tag = (el.tagName || '').toUpperCase();
    return tag === 'INPUT' || tag === 'TEXTAREA' || el.isContentEditable ||
           el.classList.contains('blocklyHtmlInput') ||
           el.classList.contains('blocklyBubbleTextarea');
  }

  // ---- Backspace/Delete 澶勭悊 ----
  document.addEventListener('keydown', function(e) {
    var isInput = isBlocklyInput(e.target);

    // 杈撳叆妗嗗唴鐨?Backspace/Delete锛氱‘淇濅笉琚樆姝?
    if (isInput && (e.key === 'Backspace' || e.key === 'Delete')) {
      return; // 涓?preventDefault锛岃鍘熺敓澶勭悊
    }

    // 闈炶緭鍏ユ鐨?Backspace锛氶樆姝㈡祻瑙堝櫒鍚庨€€
    if (e.key === 'Backspace') {
      e.preventDefault();
    }
  });

  // ---- IME 缁勫悎杈撳叆鍏滃簳 ----
  // MCEF 鐜涓?composition 浜嬩欢鍙兘涓嶈Е鍙戯紝鐢?keypress 浣滀负澶囩敤璺緞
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
      // 濡傛灉 compositionend 娌℃湁鑷姩鎻掑叆鏂囨湰锛屾墜鍔ㄦ彃鍏?
      var data = e.data || composeBuffer;
      if (data && e.target.value.indexOf(data) === -1) {
        document.execCommand('insertText', false, data);
      }
      composeBuffer = "";
    }
  });

  // ---- 鍓创鏉匡細Ctrl+C / Ctrl+V / Ctrl+X 鍏滃簳 ----
  document.addEventListener('keydown', function(e) {
    if (!isBlocklyInput(e.target)) return;
    // Ctrl+V: 纭繚绮樿创涓嶈闃绘
    if (e.ctrlKey || e.metaKey) {
      if (e.key === 'v' || e.key === 'V') {
        // 璁╂祻瑙堝櫒鍘熺敓澶勭悊绮樿创
        return;
      }
      // Ctrl+C / Ctrl+X: 纭繚澶嶅埗/鍓垏宸ヤ綔
      if (e.key === 'c' || e.key === 'C' || e.key === 'x' || e.key === 'X') {
        return; // 涓嶉樆姝紝璁╁師鐢熷鐞?
      }
    }
  });

  // ---- Ctrl+A 鍏ㄩ€夊厹搴?----
  document.addEventListener('keydown', function(e) {
    if ((e.ctrlKey || e.metaKey) && e.key === 'a' && isBlocklyInput(e.target)) {
      e.target.select();
      e.preventDefault();
    }
  });
})();

// ===== 閫氶亾涓嬫媺閫夐」锛?=涓?1=涓?2=鍖?3=鍗?4=瑗?5=涓滐級=====
var CHANNELS = [
  ["涓?(0)", "0"], ["涓?(1)", "1"], ["鍖?(2)", "2"],
  ["鍗?(3)", "3"], ["瑗?(4)", "4"], ["涓?(5)", "5"]
];

// ===== 鍙抽敭 / 涓婁笅鏂囪彍鍗?瀹屾暣涓枃鍖?=====
Blockly.Msg.UNDO = "鎾ら攢";
Blockly.Msg.REDO = "閲嶅仛";
Blockly.Msg.DUPLICATE_BLOCK = "澶嶅埗绉湪";
Blockly.Msg.DELETE_BLOCK = "鍒犻櫎绉湪";
Blockly.Msg.DELETE_X_BLOCKS = function(n) { return "鍒犻櫎 " + n + " 涓Н鏈?; };
Blockly.Msg.CLEAN_UP = "鏁寸悊绉湪";
Blockly.Msg.COLLAPSE_BLOCK = "鎶樺彔姝ょН鏈?;
Blockly.Msg.EXPAND_BLOCK = "灞曞紑姝ょН鏈?;
Blockly.Msg.COLLAPSE_ALL = "鍏ㄩ儴鎶樺彔";
Blockly.Msg.EXPAND_ALL = "鍏ㄩ儴灞曞紑";
Blockly.Msg.INLINE_INPUTS = "琛屽唴杈撳叆";
Blockly.Msg.EXTERNAL_INPUTS = "澶栭儴杈撳叆";
Blockly.Msg.DISABLE_BLOCK = "绂佺敤绉湪";
Blockly.Msg.ENABLE_BLOCK = "鍚敤绉湪";
Blockly.Msg.ADD_COMMENT = "娣诲姞娉ㄩ噴";
Blockly.Msg.REMOVE_COMMENT = "鍒犻櫎娉ㄩ噴";
Blockly.Msg.HELP = "甯姪";
Blockly.Msg.CHANGE_VALUE_TITLE = "淇敼鍊硷細";
Blockly.Msg.DELETE_ALL_BLOCKS = "鍒犻櫎鍏ㄩ儴绉湪";

// ===== 鍛戒护绉湪鍏叡涓嬫媺閫夐」 =====
// 鐩爣閫夋嫨鍣?
var CMD_TARGET = [
  ["鑷繁", "@s"], ["鎵€鏈夌帺瀹?, "@a"], ["鎵€鏈夊疄浣?, "@e"],
  ["鏈€杩戠帺瀹?, "@p"], ["闅忔満鐜╁", "@r"]
];
// 甯歌鐗╁搧
var CMD_ITEMS = [
  ["閽荤煶", "minecraft:diamond"], ["閽荤煶鍧?, "minecraft:diamond_block"],
  ["閾侀敪", "minecraft:iron_ingot"], ["閲戦敪", "minecraft:gold_ingot"],
  ["涓嬬晫鍚堥噾閿?, "minecraft:netherite_ingot"], ["鐓ょ偔", "minecraft:coal"],
  ["绾㈢煶绮?, "minecraft:redstone"], ["闈掗噾鐭?, "minecraft:lapis_lazuli"],
  ["缁垮疂鐭?, "minecraft:emerald"], ["鐭宠嫳", "minecraft:quartz"],
  ["鏈ㄦ", "minecraft:stick"], ["鐏妸", "minecraft:torch"],
  ["寮?, "minecraft:bow"], ["绠?, "minecraft:arrow"],
  ["寮?, "minecraft:crossbow"], ["涓夊弶鎴?, "minecraft:trident"],
  ["鐩剧墝", "minecraft:shield"], ["闉樼繀", "minecraft:elytra"],
  ["鐑熻姳鐏", "minecraft:firework_rocket"], ["閽撻奔绔?, "minecraft:fishing_rod"],
  ["鎵撶伀鐭?, "minecraft:flint_and_steel"], ["姘存《", "minecraft:water_bucket"],
  ["鐔斿博妗?, "minecraft:lava_bucket"], ["鐗涘ザ妗?, "minecraft:milk_bucket"],
  ["闆悆", "minecraft:snowball"], ["鏈奖鐝嶇彔", "minecraft:ender_pearl"],
  ["鏈奖涔嬬溂", "minecraft:ender_eye"], ["缁忛獙鐡?, "minecraft:experience_bottle"],
  ["闄勯瓟鐡?, "minecraft:experience_bottle"],
  ["閽荤煶鍓?, "minecraft:diamond_sword"], ["閽荤煶闀?, "minecraft:diamond_pickaxe"],
  ["閽荤煶鏂?, "minecraft:diamond_axe"], ["閽荤煶閿?, "minecraft:diamond_shovel"],
  ["閽荤煶閿?, "minecraft:diamond_hoe"],
  ["閽荤煶澶寸洈", "minecraft:diamond_helmet"], ["閽荤煶鑳哥敳", "minecraft:diamond_chestplate"],
  ["閽荤煶鎶よ吙", "minecraft:diamond_leggings"], ["閽荤煶闈村瓙", "minecraft:diamond_boots"],
  ["涓嬬晫鍚堥噾鍓?, "minecraft:netherite_sword"], ["涓嬬晫鍚堥噾闀?, "minecraft:netherite_pickaxe"],
  ["涓嬬晫鍚堥噾鏂?, "minecraft:netherite_axe"], ["涓嬬晫鍚堥噾閿?, "minecraft:netherite_shovel"],
  ["涓嬬晫鍚堥噾閿?, "minecraft:netherite_hoe"],
  ["涓嬬晫鍚堥噾澶寸洈", "minecraft:netherite_helmet"], ["涓嬬晫鍚堥噾鑳哥敳", "minecraft:netherite_chestplate"],
  ["涓嬬晫鍚堥噾鎶よ吙", "minecraft:netherite_leggings"], ["涓嬬晫鍚堥噾闈村瓙", "minecraft:netherite_boots"],
  ["閾佸墤", "minecraft:iron_sword"], ["閾侀晲", "minecraft:iron_pickaxe"],
  ["閾佹枾", "minecraft:iron_axe"], ["閾侀敼", "minecraft:iron_shovel"],
  ["閾佸ご鐩?, "minecraft:iron_helmet"], ["閾佽兏鐢?, "minecraft:iron_chestplate"],
  ["閾佹姢鑵?, "minecraft:iron_leggings"], ["閾侀澊瀛?, "minecraft:iron_boots"],
  ["闈㈠寘", "minecraft:bread"], ["鑻规灉", "minecraft:apple"],
  ["閲戣嫻鏋?, "minecraft:golden_apple"], ["闄勯瓟閲戣嫻鏋?, "minecraft:enchanted_golden_apple"],
  ["鐔熺尓鎺?, "minecraft:cooked_porkchop"], ["鐗涙帓", "minecraft:cooked_beef"],
  ["鐔熼浮鑲?, "minecraft:cooked_chicken"], ["鐔熼硶楸?, "minecraft:cooked_cod"],
  ["鑳¤悵鍗?, "minecraft:carrot"], ["椹搩钖?, "minecraft:potato"],
  ["鐑ら┈閾冭柉", "minecraft:baked_potato"], ["灏忛害", "minecraft:wheat"],
  ["瑗跨摐鐗?, "minecraft:melon_slice"], ["鐢滄祮鏋?, "minecraft:sweet_berries"],
  ["铔嬬硶", "minecraft:cake"], ["鏇插", "minecraft:cookie"],
  ["铚傝湝鐡?, "minecraft:honey_bottle"], ["铇戣弴鐓?, "minecraft:mushroom_stew"],
  ["楠ㄧ矇", "minecraft:bone_meal"], ["涔︿笌绗?, "minecraft:writable_book"],
  ["鎴愪功", "minecraft:written_book"], ["闄勯瓟涔?, "minecraft:enchanted_book"],
  ["鍛戒护鏂瑰潡", "minecraft:command_block"], ["淇℃爣", "minecraft:beacon"],
  ["涓嶆鍥捐吘", "minecraft:totem_of_undying"], ["鍛藉悕鐗?, "minecraft:name_tag"],
  ["闉?, "minecraft:saddle"], ["鎷寸怀", "minecraft:lead"],
  ["绾㈢煶涓户鍣?, "minecraft:repeater"], ["绾㈢煶姣旇緝鍣?, "minecraft:comparator"],
  ["娲诲", "minecraft:piston"], ["榛忔€ф椿濉?, "minecraft:sticky_piston"],
  ["瑙傚療鑰?, "minecraft:observer"], ["婕忔枟", "minecraft:hopper"],
  ["TNT", "minecraft:tnt"], ["鐑熻姳涔嬫槦", "minecraft:firework_star"],
  ["鑽按", "minecraft:potion"], ["鍠锋簠鑽按", "minecraft:splash_potion"],
  ["婊炵暀鑽按", "minecraft:lingering_potion"]
];
// 甯歌瀹炰綋
var CMD_ENTITIES = [
  ["鐗?, "minecraft:cow"], ["缇?, "minecraft:sheep"], ["鐚?, "minecraft:pig"],
  ["楦?, "minecraft:chicken"], ["椹?, "minecraft:horse"],
  ["椹?, "minecraft:donkey"], ["楠?, "minecraft:mule"],
  ["鐙?, "minecraft:wolf"], ["鐚?, "minecraft:cat"], ["璞圭尗", "minecraft:ocelot"],
  ["楣﹂箟", "minecraft:parrot"], ["鍏斿瓙", "minecraft:rabbit"],
  ["鐙愮嫺", "minecraft:fox"], ["鐔婄尗", "minecraft:panda"],
  ["铚滆渹", "minecraft:bee"], ["娴疯睔", "minecraft:dolphin"],
  ["缇婇┘", "minecraft:llama"], ["琛屽晢缇婇┘", "minecraft:trader_llama"],
  ["娴烽緹", "minecraft:turtle"], ["槌曢奔", "minecraft:cod"],
  ["椴戦奔", "minecraft:salmon"], ["娌宠睔", "minecraft:pufferfish"],
  ["鐑甫楸?, "minecraft:tropical_fish"], ["楸块奔", "minecraft:squid"],
  ["鍙戝厜楸块奔", "minecraft:glow_squid"], ["铦岃毆", "minecraft:tadpole"],
  ["闈掕洐", "minecraft:frog"],
  ["鏉戞皯", "minecraft:villager"], ["娴佹氮鍟嗕汉", "minecraft:wandering_trader"],
  ["鍍靛案鏉戞皯", "minecraft:zombie_villager"],
  ["鍍靛案", "minecraft:zombie"], ["灏稿３", "minecraft:husk"],
  ["婧哄案", "minecraft:drowned"], ["楠烽珔", "minecraft:skeleton"],
  ["娴佹氮鑰?, "minecraft:stray"], ["鍑嬮浂楠烽珔", "minecraft:wither_skeleton"],
  ["鑻﹀姏鎬?, "minecraft:creeper"], ["鏈奖浜?, "minecraft:enderman"],
  ["鏈奖铻?, "minecraft:endermite"], ["铚樿洓", "minecraft:spider"],
  ["娲炵┐铚樿洓", "minecraft:cave_spider"], ["鍙茶幈濮?, "minecraft:slime"],
  ["宀╂祮鎬?, "minecraft:magma_cube"], ["锠硅櫕", "minecraft:silverfish"],
  ["濂冲帆", "minecraft:witch"], ["鍗亾澹?, "minecraft:vindicator"],
  ["鍞ら瓟鑰?, "minecraft:evoker"], ["鎺犲ず鑰?, "minecraft:pillager"],
  ["鍔帬鍏?, "minecraft:ravager"], ["骞荤考", "minecraft:phantom"],
  ["鐑堢劙浜?, "minecraft:blaze"], ["鎭堕瓊", "minecraft:ghast"],
  ["宀╂祮鎬?, "minecraft:magma_cube"], ["鏈奖榫?, "minecraft:ender_dragon"],
  ["鍑嬮浂", "minecraft:wither"], ["閾佸個鍎?, "minecraft:iron_golem"],
  ["闆個鍎?, "minecraft:snow_golem"], ["鎮︾伒", "minecraft:allay"],
  ["鐩戝畧鑰?, "minecraft:warden"], ["鐚伒", "minecraft:piglin"],
  ["鐚伒铔叺", "minecraft:piglin_brute"], ["鐤ｇ尓鍏?, "minecraft:hoglin"],
  ["鍍靛案鐤ｇ尓鍏?, "minecraft:zoglin"], ["鐐藉吔", "minecraft:strider"],
  ["灞辩緤", "minecraft:goat"], ["鍡呮帰鍏?, "minecraft:sniffer"],
  ["楠嗛┘", "minecraft:camel"], ["鐘扮嫵", "minecraft:armadillo"],
  ["寮╅浮", "minecraft:breeze"], ["鏃嬮浜?, "minecraft:breeze_wind_charge"],
  ["闂數鑻﹀姏鎬?, "minecraft:creeper"], ["鍍靛案椹?, "minecraft:zombie_horse"],
  ["楠烽珔椹?, "minecraft:skeleton_horse"]
];
// 鑽按鏁堟灉
var CMD_EFFECTS = [
  ["閫熷害", "minecraft:speed"], ["缂撴參", "minecraft:slowness"],
  ["鎬ヨ揩", "minecraft:haste"], ["鎸栨帢鐤插姵", "minecraft:mining_fatigue"],
  ["鍔涢噺", "minecraft:strength"], ["鐬棿娌荤枟", "minecraft:instant_health"],
  ["鐬棿浼ゅ", "minecraft:instant_damage"], ["璺宠穬鎻愬崌", "minecraft:jump_boost"],
  ["鍙嶈儍", "minecraft:nausea"], ["鐢熷懡鎭㈠", "minecraft:regeneration"],
  ["鎶楁€ф彁鍗?, "minecraft:resistance"], ["闃茬伀", "minecraft:fire_resistance"],
  ["姘翠笅鍛煎惛", "minecraft:water_breathing"], ["闅愯韩", "minecraft:invisibility"],
  ["澶辨槑", "minecraft:blindness"], ["澶滆", "minecraft:night_vision"],
  ["楗ラタ", "minecraft:hunger"], ["铏氬急", "minecraft:weakness"],
  ["涓瘨", "minecraft:poison"], ["鍑嬮浂", "minecraft:wither"],
  ["鐢熷懡鎻愬崌", "minecraft:health_boost"], ["鍚告敹", "minecraft:absorption"],
  ["楗遍", "minecraft:saturation"], ["鍙戝厜", "minecraft:glowing"],
  ["椋樻诞", "minecraft:levitation"], ["骞歌繍", "minecraft:luck"],
  ["闇夎繍", "minecraft:unluck"], ["缂撻檷", "minecraft:slow_falling"],
  ["娴疯睔鐨勬仼鎯?, "minecraft:dolphins_grace"], ["娼秾鑳介噺", "minecraft:conduit_power"]
];
// 甯歌鏂瑰潡
var CMD_BLOCKS = [
  ["鐭冲ご", "minecraft:stone"], ["鑺卞矖宀?, "minecraft:granite"],
  ["闂暱宀?, "minecraft:diorite"], ["瀹夊北宀?, "minecraft:andesite"],
  ["鍦嗙煶", "minecraft:cobblestone"], ["娣辨澘宀?, "minecraft:deepslate"],
  ["娣辨澘宀╁渾鐭?, "minecraft:cobbled_deepslate"], ["鍑濈伆宀?, "minecraft:tuff"],
  ["鑽夋柟鍧?, "minecraft:grass_block"], ["娉ュ湡", "minecraft:dirt"],
  ["鐮傚湡", "minecraft:coarse_dirt"], ["鐮傜牼", "minecraft:gravel"],
  ["娌欏瓙", "minecraft:sand"], ["绾㈡矙", "minecraft:red_sand"],
  ["绾㈡矙鐭?, "minecraft:red_sandstone"], ["鐮傚博", "minecraft:sandstone"],
  ["姗℃湪鍘熸湪", "minecraft:oak_log"], ["姗℃湪鏈ㄦ澘", "minecraft:oak_planks"],
  ["姗℃爲鏍戝彾", "minecraft:oak_leaves"], ["姗℃湪鏍戣嫍", "minecraft:oak_sapling"],
  ["鐧芥ˇ鍘熸湪", "minecraft:birch_log"], ["鐧芥ˇ鏈ㄦ澘", "minecraft:birch_planks"],
  ["鐧芥ˇ鏍戝彾", "minecraft:birch_leaves"],
  ["浜戞潐鍘熸湪", "minecraft:spruce_log"], ["浜戞潐鏈ㄦ澘", "minecraft:spruce_planks"],
  ["閲戝悎娆㈠師鏈?, "minecraft:acacia_log"], ["閲戝悎娆㈡湪鏉?, "minecraft:acacia_planks"],
  ["娣辫壊姗℃湪鍘熸湪", "minecraft:dark_oak_log"], ["娣辫壊姗℃湪鏈ㄦ澘", "minecraft:dark_oak_planks"],
  ["妯辫姳鍘熸湪", "minecraft:cherry_log"], ["妯辫姳鏈ㄦ澘", "minecraft:cherry_planks"],
  ["绔瑰瓙", "minecraft:bamboo"], ["绔圭瑡", "minecraft:bamboo_sapling"],
  ["鐜荤拑", "minecraft:glass"], ["鐜荤拑鏉?, "minecraft:glass_pane"],
  ["鐮栧潡", "minecraft:bricks"], ["鐭崇爾", "minecraft:stone_bricks"],
  ["鑻旂煶鐮?, "minecraft:mossy_stone_bricks"], ["瑁傜汗鐭崇爾", "minecraft:cracked_stone_bricks"],
  ["娣辨澘宀╃爾", "minecraft:deepslate_bricks"], ["涓嬬晫鐮栧潡", "minecraft:nether_bricks"],
  ["鐮傚博", "minecraft:sandstone"], ["骞虫粦鐮傚博", "minecraft:smooth_sandstone"],
  ["鐭宠嫳鍧?, "minecraft:quartz_block"], ["骞虫粦鐭宠嫳鍧?, "minecraft:smooth_quartz"],
  ["绱弨鍧?, "minecraft:purpur_block"], ["鏈湴鐭?, "minecraft:end_stone"],
  ["榛戞洔鐭?, "minecraft:obsidian"], ["鍝常鐨勯粦鏇滅煶", "minecraft:crying_obsidian"],
  ["涓嬬晫鍚堥噾鍧?, "minecraft:netherite_block"], ["閽荤煶鍧?, "minecraft:diamond_block"],
  ["閲戝潡", "minecraft:gold_block"], ["閾佸潡", "minecraft:iron_block"],
  ["缁垮疂鐭冲潡", "minecraft:emerald_block"], ["绾㈢煶鍧?, "minecraft:redstone_block"],
  ["闈掗噾鐭冲潡", "minecraft:lapis_block"], ["鐓ょ偔鍧?, "minecraft:coal_block"],
  ["鍐?, "minecraft:ice"], ["娴啺", "minecraft:packed_ice"],
  ["钃濆啺", "minecraft:blue_ice"], ["闆潡", "minecraft:snow_block"],
  ["闆眰", "minecraft:snow"], ["宀╂祮鍧?, "minecraft:magma_block"],
  ["姘?, "minecraft:water"], ["鐔斿博", "minecraft:lava"],
  ["宸ヤ綔鍙?, "minecraft:crafting_table"], ["鐔旂倝", "minecraft:furnace"],
  ["楂樼倝", "minecraft:blast_furnace"], ["鐑熺啅鐐?, "minecraft:smoker"],
  ["绠卞瓙", "minecraft:chest"], ["闄烽槺绠?, "minecraft:trapped_chest"],
  ["鏈奖绠?, "minecraft:ender_chest"], ["鏈ㄦ《", "minecraft:barrel"],
  ["淇℃爣", "minecraft:beacon"], ["娴锋櫠鐏?, "minecraft:sea_lantern"],
  ["娴锋櫠鐭?, "minecraft:prismarine"], ["娴锋櫠鐭崇爾", "minecraft:prismarine_bricks"],
  ["鏆楁捣鏅剁煶", "minecraft:dark_prismarine"],
  ["鐏妸", "minecraft:torch"], ["鐏甸瓊鐏妸", "minecraft:soul_torch"],
  ["绾㈢煶鐏妸", "minecraft:redstone_torch"], ["绾㈢煶绮?, "minecraft:redstone_wire"],
  ["绾㈢煶鐏?, "minecraft:redstone_lamp"], ["鎷夋潌", "minecraft:lever"],
  ["鐭虫寜閽?, "minecraft:stone_button"], ["鏈ㄦ寜閽?, "minecraft:oak_button"],
  ["鐭冲帇鍔涙澘", "minecraft:stone_pressure_plate"], ["鏈ㄥ帇鍔涙澘", "minecraft:oak_pressure_plate"],
  ["绾㈢煶涓户鍣?, "minecraft:repeater"], ["绾㈢煶姣旇緝鍣?, "minecraft:comparator"],
  ["娲诲", "minecraft:piston"], ["榛忔€ф椿濉?, "minecraft:sticky_piston"],
  ["瑙傚療鑰?, "minecraft:observer"], ["婕忔枟", "minecraft:hopper"],
  ["鎶曟幏鍣?, "minecraft:dropper"], ["鍙戝皠鍣?, "minecraft:dispatcher"],
  ["TNT", "minecraft:tnt"], ["钀ョ伀", "minecraft:campfire"],
  ["鐏甸瓊钀ョ伀", "minecraft:soul_campfire"], ["骞茶崏鍧?, "minecraft:hay_block"],
  ["鍗楃摐", "minecraft:pumpkin"], ["鍗楃摐鐏?, "minecraft:jack_o_lantern"],
  ["瑗跨摐", "minecraft:melon"], ["铔嬬硶", "minecraft:cake"],
  ["铚傝湝鍧?, "minecraft:honey_block"], ["铚傚发", "minecraft:honeycomb_block"],
  ["铚傜", "minecraft:beehive"], ["铚傚发锛堣嚜鐒讹級", "minecraft:bee_nest"],
  ["铇戣弴鏂瑰潡", "minecraft:red_mushroom_block"], ["铇戣弴", "minecraft:red_mushroom"],
  ["鑿屼笣", "minecraft:mycelium"], ["鐏板寲鍦?, "minecraft:podzol"],
  ["鑿屽博", "minecraft:netherrack"], ["鐏甸瓊娌?, "minecraft:soul_sand"],
  ["鐏甸瓊鍦?, "minecraft:soul_soil"], ["钀ょ煶", "minecraft:glowstone"],
  ["鏈湴鐑?, "minecraft:end_rod"], ["鍩哄博", "minecraft:bedrock"],
  ["閲嶇敓閿?, "minecraft:respawn_anchor"], ["鍝常榛戞洔鐭?, "minecraft:crying_obsidian"],
  ["鐧芥贩鍑濆湡", "minecraft:white_concrete"], ["鐧介櫠鐡?, "minecraft:white_terracotta"],
  ["鐧界緤姣?, "minecraft:white_wool"], ["鐧藉簥", "minecraft:white_bed"],
  ["榛戞贩鍑濆湡", "minecraft:black_concrete"], ["榛戦櫠鐡?, "minecraft:black_terracotta"],
  ["榛戠緤姣?, "minecraft:black_wool"], ["榛戝簥", "minecraft:black_bed"],
  ["绾㈡贩鍑濆湡", "minecraft:red_concrete"], ["绾㈤櫠鐡?, "minecraft:red_terracotta"],
  ["绾㈢緤姣?, "minecraft:red_wool"], ["绾㈠簥", "minecraft:red_bed"],
  ["钃濇贩鍑濆湡", "minecraft:blue_concrete"], ["钃濋櫠鐡?, "minecraft:blue_terracotta"],
  ["钃濈緤姣?, "minecraft:blue_wool"], ["钃濆簥", "minecraft:blue_bed"],
  ["缁挎贩鍑濆湡", "minecraft:green_concrete"], ["缁块櫠鐡?, "minecraft:green_terracotta"],
  ["缁跨緤姣?, "minecraft:green_wool"], ["缁垮簥", "minecraft:green_bed"],
  ["榛勬贩鍑濆湡", "minecraft:yellow_concrete"], ["榛勯櫠鐡?, "minecraft:yellow_terracotta"],
  ["榛勭緤姣?, "minecraft:yellow_wool"], ["榛勫簥", "minecraft:yellow_bed"],
  ["涔︽灦", "minecraft:bookshelf"], ["闄勯瓟鍙?, "minecraft:enchanting_table"],
  ["閾佹爡鏍?, "minecraft:iron_bars"], ["鐜荤拑鏉?, "minecraft:glass_pane"],
  ["姗℃湪鏍呮爮", "minecraft:oak_fence"], ["姗℃湪鏍呮爮闂?, "minecraft:oak_fence_gate"],
  ["姗℃湪闂?, "minecraft:oak_door"], ["姗℃湪娲绘澘闂?, "minecraft:oak_trapdoor"],
  ["姊瓙", "minecraft:ladder"], ["閾侀棬", "minecraft:iron_door"],
  ["閾佹椿鏉块棬", "minecraft:iron_trapdoor"], ["鑴氭墜鏋?, "minecraft:scaffolding"]
];

// ===== 鑷畾涔夌Н鏈紙JSON 瀹氫箟锛?====
Blockly.common.defineBlocksWithJsonArray([
  // ========== 杈撳叆/杈撳嚭锛堟墿鍏呯増锛?=========
  {
    "type": "cb_cin",
    "message0": "璇诲彇杈撳叆 %1",
    "args0": [{ "type": "field_dropdown", "name": "CHANNEL", "options": CHANNELS }],
    "output": "Number", "colour": 230,
    "tooltip": "璇诲彇鏌愰潰閭诲眳鏈濇湰鏂瑰潡鍙戝嚭鐨勭孩鐭冲己搴?(0-15)"
  },
  {
    "type": "cb_cin_all",
    "message0": "璇诲彇鎵€鏈夐潰鏈€澶у€?,
    "output": "Number", "colour": 230,
    "tooltip": "璇诲彇鎵€鏈?涓潰鐨勭孩鐭冲己搴︼紝杩斿洖鏈€澶х殑閭ｄ釜"
  },
  {
    "type": "cb_input_changed",
    "message0": "杈撳叆鍙樺寲? %1",
    "args0": [{ "type": "field_dropdown", "name": "CHANNEL", "options": CHANNELS }],
    "output": "Boolean", "colour": 230,
    "tooltip": "妫€娴嬫煇闈㈣緭鍏ユ槸鍚︿笌涓婃璋冪敤鏃朵笉鍚岋紙杈规部妫€娴?鎸夐挳鍘绘姈锛夈€傛寜涓€娆℃寜閽彧瑙﹀彂涓€娆★紝涓嶄細鍥犱俊鍙锋寔缁珮鐢靛钩琚瘑鍒负澶氭鎸変笅"
  },

  // ========== 瀛楃涓叉暟缁勶紙涓€缁达級==========
  {
    "type": "cb_set_string",
    "message0": "璁炬枃鏈?%1 涓?%2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鍚嶅瓧" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "瀛樹竴涓寔涔呭瓧绗︿覆"
  },
  {
    "type": "cb_get_string",
    "message0": "鍙栨枃鏈?%1",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "鍚嶅瓧" }],
    "output": "String", "colour": 330,
    "tooltip": "璇诲彇涔嬪墠瀛樼殑瀛楃涓诧紝娌″瓨杩囪繑鍥炵┖鏂囨湰"
  },
  {
    "type": "cb_array_add",
    "message0": "鏁扮粍 %1 娣诲姞 %2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鏁扮粍1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "寰€瀛楃涓叉暟缁勬湯灏捐拷鍔犱竴涓厓绱狅紙鍏佽閲嶅锛?
  },
  {
    "type": "cb_array_add_once",
    "message0": "鏁扮粍 %1 鍘婚噸娣诲姞 %2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鏁扮粍1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "鍙湁鏁扮粍閲岃繕娌℃湁鏃舵墠娣诲姞锛堝幓閲嶏級"
  },
  {
    "type": "cb_array_remove",
    "message0": "鏁扮粍 %1 绉婚櫎 %2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鏁扮粍1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "浠庢暟缁勯噷鍒犳帀绗竴涓尮閰嶉」"
  },
  {
    "type": "cb_array_clear",
    "message0": "娓呯┖鏁扮粍 %1",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "鏁扮粍1" }],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "娓呯┖鏁翠釜瀛楃涓叉暟缁?
  },
  {
    "type": "cb_array_size",
    "message0": "鏁扮粍 %1 闀垮害",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "鏁扮粍1" }],
    "output": "Number", "colour": 330,
    "tooltip": "鏁扮粍閲屾湁鍑犱釜鍏冪礌"
  },
  {
    "type": "cb_array_get",
    "message0": "鏁扮粍 %1 绗?%2 涓?,
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鏁扮粍1" },
      { "type": "input_value", "name": "IDX", "check": "Number" }
    ],
    "output": "String", "colour": 330,
    "tooltip": "鍙栫 N 涓厓绱狅紙浠?0 寮€濮嬶級锛岃秺鐣岃繑鍥炵┖鏂囨湰"
  },
  {
    "type": "cb_array_find",
    "message0": "鏁扮粍 %1 涓?%2 鐨勪綅缃?,
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鏁扮粍1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "output": "Number", "colour": 330,
    "tooltip": "杩斿洖浣嶇疆锛堜粠 0 寮€濮嬶級锛屼笉鍦ㄦ暟缁勯噷杩斿洖 -1"
  },
  {
    "type": "cb_array_join",
    "message0": "鏁扮粍 %1 鐢?%2 杩炴帴",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鏁扮粍1" },
      { "type": "input_value", "name": "SEP", "check": "String" }
    ],
    "output": "String", "colour": 330,
    "tooltip": "鎶婃暟缁勬嫾鎴愪竴娈垫枃瀛楋紝濡傜敤銆屻€併€嶈繛鎴?寮犱笁銆佹潕鍥?
  },

  // ========== 瀛楃涓蹭簩缁存暟缁勶紙琛?脳 鍒楋紝灏忛娇杞姞琛岋級==========
  {
    "type": "cb_array2d_init",
    "message0": "鍒涘缓浜岀淮鏁扮粍 %1 琛屾暟 %2 鍒楁暟 %3",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "琛ㄦ牸1" },
      { "type": "field_input", "name": "ROWS", "text": "3" },
      { "type": "field_input", "name": "COLS", "text": "3" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "鍒涘缓琛屾暟脳鍒楁暟鐨勬柟褰簩缁存暟缁勶細鐩存帴濉鏁板拰鍒楁暟锛屼笅闈㈣嚜鍔ㄥ嚭鐜板搴旂殑鏍煎瓙锛堟瘡琛屾爣绗嚑琛岋級锛屼笉鐢ㄥ啀鐐归娇杞姞琛?
  },
  {
    "type": "cb_array2d_set",
    "message0": "浜岀淮鏁扮粍 %1 绗?%2 琛?绗?%3 鍒?璁句负 %4",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "琛ㄦ牸1" },
      { "type": "input_value", "name": "ROW", "check": "Number" },
      { "type": "input_value", "name": "COL", "check": "Number" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "鍐欏叆鏌愪釜鏍煎瓙锛堣銆佸垪閮戒粠 0 璧凤級锛岃鎴栧垪涓嶅浼氳嚜鍔ㄨˉ绌?
  },
  {
    "type": "cb_array2d_get",
    "message0": "浜岀淮鏁扮粍 %1 绗?%2 琛?绗?%3 鍒?,
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "琛ㄦ牸1" },
      { "type": "input_value", "name": "ROW", "check": "Number" },
      { "type": "input_value", "name": "COL", "check": "Number" }
    ],
    "output": "String", "colour": 330,
    "tooltip": "璇绘煇涓牸瀛愶紝瓒婄晫杩斿洖绌烘枃鏈?
  },
  {
    "type": "cb_array2d_rows",
    "message0": "浜岀淮鏁扮粍 %1 琛屾暟",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "琛ㄦ牸1" }],
    "output": "Number", "colour": 330,
    "tooltip": "鏈夊嚑琛?
  },
  {
    "type": "cb_array2d_cols",
    "message0": "浜岀淮鏁扮粍 %1 鍒楁暟",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "琛ㄦ牸1" }],
    "output": "Number", "colour": 330,
    "tooltip": "鏈夊嚑鍒?
  },
  {
    "type": "cb_array2d_find",
    "message0": "浜岀淮鏁扮粍 %1 涓?%2 鎵€鍦ㄨ",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "琛ㄦ牸1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "output": "Number", "colour": 330,
    "tooltip": "鍦ㄦ暣寮犺〃閲屾煡鎵撅紝杩斿洖琛屽彿锛? 璧凤級锛屾壘涓嶅埌杩斿洖 -1"
  },
  {
    "type": "cb_array2d_row_join",
    "message0": "浜岀淮鏁扮粍 %1 绗?%2 琛?鐢?%3 杩炴帴",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "琛ㄦ牸1" },
      { "type": "input_value", "name": "ROW", "check": "Number" },
      { "type": "input_value", "name": "SEP", "check": "String" }
    ],
    "output": "String", "colour": 330,
    "tooltip": "鎶婃煇涓€琛屾嫾鎴愪竴娈垫枃瀛?
  },
  {
    "type": "cb_array2d_clear",
    "message0": "娓呯┖浜岀淮鏁扮粍 %1",
    "args0": [{ "type": "field_input", "name": "KEY", "text": "琛ㄦ牸1" }],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "娓呯┖鏁村紶琛?
  },

  // ========== 鐜╁锛堣瘑鍒皝鎸変簡鎸夐挳锛?=========
  {
    "type": "cb_nearest_player",
    "message0": "鏈€杩戠殑鐜╁鍚?,
    "output": "String", "colour": 20,
    "tooltip": "绂讳唬鐮佹柟鍧楁渶杩戠殑鐜╁鍚嶅瓧锛?4鏍煎唴锛夛紝娌′汉杩斿洖绌烘枃鏈€傜敤鏉ュ垽鏂槸璋佹寜浜嗘寜閽?
  },
  {
    "type": "cb_nearest_player_r",
    "message0": "鍗婂緞 %1 鍐呮渶杩戠殑鐜╁鍚?,
    "args0": [{ "type": "input_value", "name": "R", "check": "Number" }],
    "output": "String", "colour": 20,
    "tooltip": "闄愬畾鍗婂緞锛堟牸锛夊唴鎵炬渶杩戠殑鐜╁"
  },
  {
    "type": "cb_player_count",
    "message0": "闄勮繎鐜╁鏁?,
    "output": "Number", "colour": 20,
    "tooltip": "浠ｇ爜鏂瑰潡 64 鏍煎唴鏈夊灏戠帺瀹?
  },
  {
    "type": "cb_who_used",
    "message0": "璋佹寜杩?鐩稿浣嶇疆 X%1 Y%2 Z%3",
    "args0": [
      { "type": "input_value", "name": "DX", "check": "Number" },
      { "type": "input_value", "name": "DY", "check": "Number" },
      { "type": "input_value", "name": "DZ", "check": "Number" }
    ],
    "output": "String", "colour": 20,
    "tooltip": "绮剧‘璇嗗埆锛氳皝鍙抽敭鎸夎繃杩欎釜浣嶇疆鐨勬柟鍧楋紙鎸夐挳瑁呰タ闈㈠氨濉?X=-1,Y=0,Z=0锛夈€備笉闈犺窛绂荤寽锛屽浜哄洿鍦ㄤ竴璧蜂篃鍙鐪熸鎸変笅鍘荤殑閭ｄ釜"
  },
  {
    "type": "cb_who_used_nearby",
    "message0": "璋佹寜杩?鍗婂緞 %1 鍐呯殑鏂瑰潡",
    "args0": [{ "type": "input_value", "name": "R", "check": "Number" }],
    "output": "String", "colour": 20,
    "tooltip": "鐪佷簨鐗堬細涓嶇敤绠楀潗鏍囷紝鐩存帴闂€岄檮杩戣繖鍦堥噷鍒氭墠鏄皝鎸夌殑銆嶏紙鍙栨椂闂存渶鏂扮殑閭ｄ釜锛?
  },
  {
    "type": "cb_cmd_as",
    "message0": "浠ョ帺瀹?%1 韬唤鎵ц鍛戒护 %2",
    "args0": [
      { "type": "input_value", "name": "NAME", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 290,
    "tooltip": "浠ヨ鐜╁韬唤+鏈€楂樻潈闄愭墽琛屽懡浠わ細鍛戒护閲岀殑 @s 鎸囧悜浠栵紝涓斾笉闇€瑕佷粬鏄?OP銆佹湇鍔″櫒寮€鍛戒护涔熻兘鐢?
  },

  // ========== execute 鏉′欢鍒ゆ柇锛堝甫杩斿洖鍊硷級==========
  {
    "type": "cb_cmd_test",
    "message0": "鍛戒护鎴愮珛? %1",
    "args0": [{ "type": "input_value", "name": "CMD", "check": "String" }],
    "output": "Boolean", "colour": 45,
    "tooltip": "涓撶敤浜?execute 鏉′欢鍒ゆ柇锛氭潯浠舵垚绔嬭繑鍥炵湡锛屼笉鎴愮珛杩斿洖鍋囥€備緥锛歟xecute if block ~ ~1 ~ minecraft:stone"
  },
  {
    "type": "cb_cmd_result",
    "message0": "鎵ц鍛戒护 %1 鍙栫粨鏋?,
    "args0": [{ "type": "input_value", "name": "CMD", "check": "String" }],
    "output": "Number", "colour": 45,
    "tooltip": "杩斿洖鍛戒护缁撴灉鏁板€硷細0=鏉′欢涓嶆垚绔?澶辫触锛?=鎴愬姛锛屽叾浠?store result 鍙栧埌鐨勬暟锛堝 data get銆乻coreboard get锛?
  },
  {
    "type": "cb_cmd_result_as",
    "message0": "浠ョ帺瀹?%1 鎵ц鍛戒护 %2 鍙栫粨鏋?,
    "args0": [
      { "type": "input_value", "name": "NAME", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "output": "Number", "colour": 45,
    "tooltip": "浠ヨ鐜╁韬唤鎵ц骞跺彇缁撴灉鍊硷紙@s 鎸囧悜浠栵紝鏉冮檺鏈€楂橈級"
  },

  // ========== 璁板垎鏉胯鍐欙紙getScore / setScore / addScore锛?=========
  {
    "type": "cb_get_score",
    "message0": "璇诲垎鏁?鐩爣 %1 鐜╁ %2",
    "args0": [
      { "type": "field_input", "name": "OBJ", "text": "money" },
      { "type": "input_value", "name": "PLAYER", "check": "String" }
    ],
    "output": "Number", "colour": 200,
    "tooltip": "璇诲彇鏌愮帺瀹跺湪鏌愪釜璁板垎鏉跨洰鏍囦笂鐨勫垎鏁帮紝鏌ヤ笉鍒拌繑鍥?0锛堟渶楂樻潈闄愶紝鏈嶅姟鍣ㄧ鐢ㄥ懡浠や篃鑳借锛?
  },
  {
    "type": "cb_set_score",
    "message0": "璁惧垎鏁?鐩爣 %1 鐜╁ %2 鍒嗘暟 %3",
    "args0": [
      { "type": "field_input", "name": "OBJ", "text": "money" },
      { "type": "input_value", "name": "PLAYER", "check": "String" },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 200,
    "tooltip": "璁剧疆鏌愮帺瀹跺湪璁板垎鏉跨洰鏍囦笂鐨勫垎鏁帮紙鐩爣涓嶅瓨鍦ㄤ細鑷姩寤?dummy 鐩爣锛?
  },
  {
    "type": "cb_add_score",
    "message0": "鏀瑰垎鏁?鐩爣 %1 鐜╁ %2 澧炲噺 %3",
    "args0": [
      { "type": "field_input", "name": "OBJ", "text": "money" },
      { "type": "input_value", "name": "PLAYER", "check": "String" },
      { "type": "input_value", "name": "DELTA", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 200,
    "tooltip": "缁欐煇鐜╁鍦ㄨ鍒嗘澘鐩爣涓婄殑鍒嗘暟澧炲噺锛屽～璐熸暟鍗冲噺锛堢洰鏍囦笉瀛樺湪浼氳嚜鍔ㄥ缓 dummy 鐩爣锛?
  },

  // ========== execute 鏉′欢鍛戒护锛堢嫭绔嬫澘鍧楋紝涓撳仛鍒ゆ柇锛?=========
  {
    "type": "cb_exec_if_block",
    "message0": "execute 鑻ユ柟鍧?鐩稿 %1 %2 %3 鏄?%4 鍒欒繍琛?%5",
    "args0": [
      { "type": "field_input", "name": "DX", "text": "0" },
      { "type": "field_input", "name": "DY", "text": "0" },
      { "type": "field_input", "name": "DZ", "text": "0" },
      { "type": "input_value", "name": "BLOCK", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute if block ~dx ~dy ~dz <鏂瑰潡ID> run <鍛戒护>锛氭娴嬩唬鐮佹柟鍧楅檮杩戞煇鏂瑰潡鏄惁涓烘寚瀹氭柟鍧楋紙鍧愭爣鐩稿鏂瑰潡涓績锛? 0 0=鑷韩锛夈€備緥锛氬ご椤舵槸鐭冲ご鍒?say hi"
  },
  {
    "type": "cb_exec_if_entity",
    "message0": "execute 鑻ュ瓨鍦ㄥ疄浣?%1 鍒欒繍琛?%2",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute if entity <閫夋嫨鍣? run <鍛戒护>锛氬 @a銆丂p銆丂e[type=minecraft:player]"
  },
  {
    "type": "cb_exec_unless_entity",
    "message0": "execute 鑻ヤ笉瀛樺湪瀹炰綋 %1 鍒欒繍琛?%2",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute unless entity <閫夋嫨鍣? run <鍛戒护>锛氬疄浣撲笉瀛樺湪鏃舵墠鎵ц"
  },
  {
    "type": "cb_exec_if_items",
    "message0": "execute 鑻ュ疄浣?%1 妲戒綅 %2 鍚墿鍝?%3 鍒欒繍琛?%4",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "SLOT", "check": "String" },
      { "type": "input_value", "name": "ITEM", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute if items entity <閫夋嫨鍣? <妲戒綅> <鐗╁搧> run <鍛戒护>锛氭Ы浣嶅 weapon.mainhand锛岀墿鍝佸 minecraft:diamond"
  },
  {
    "type": "cb_exec_if_predicate",
    "message0": "execute 鑻ヨ皳璇?%1 鎴愮珛 鍒欒繍琛?%2",
    "args0": [
      { "type": "input_value", "name": "PRED", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute if predicate <璋撹瘝璧勬簮浣嶇疆> run <鍛戒护>锛氱敤鏁版嵁鍖呰皳璇嶅仛澶嶆潅鍒ゆ柇"
  },
  {
    "type": "cb_exec_as_at",
    "message0": "execute 浠?%1 韬唤 鍦ㄥ叾浣嶇疆杩愯 %2",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute as <閫夋嫨鍣? at @s run <鍛戒护>锛氬懡浠や互璇ュ疄浣撲负鎵ц鑰呫€佸湪鍏跺潗鏍?鏈濆悜鎵ц锛園s 鎸囧悜浠栵級"
  },
  {
    "type": "cb_exec_as",
    "message0": "execute 浠?%1 韬唤杩愯 %2",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute as <閫夋嫨鍣? run <鍛戒护>锛氬彧鏀规墽琛岃€咃紙@s 鎸囧悜浠栵級锛屼笉鏀规墽琛屼綅缃€備緥锛歛s @a run say hi 璁╂墍鏈夌帺瀹惰 hi"
  },
  {
    "type": "cb_exec_at",
    "message0": "execute 鍦?%1 浣嶇疆杩愯 %2",
    "args0": [
      { "type": "input_value", "name": "SEL", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute at <閫夋嫨鍣? run <鍛戒护>锛氬彧鏀规墽琛屼綅缃?鏈濆悜/缁村害锛屼笉鏀规墽琛岃€呫€備緥锛歛t @p run setblock ~ ~ ~ stone 鍦ㄧ帺瀹惰剼涓嬫斁鐭冲ご"
  },
  {
    "type": "cb_exec_positioned",
    "message0": "execute 鍦ㄥ潗鏍?%1 %2 %3 杩愯 %4",
    "args0": [
      { "type": "field_input", "name": "X", "text": "0" },
      { "type": "field_input", "name": "Y", "text": "0" },
      { "type": "field_input", "name": "Z", "text": "0" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute positioned <x> <y> <z> run <鍛戒护>锛氬湪鎸囧畾涓栫晫鍧愭爣鎵ц锛堝彲鍐?~ ~1 ~ 鐩稿鍧愭爣锛?
  },
  {
    "type": "cb_exec_store_result",
    "message0": "execute 瀛樼粨鏋滃埌 鐜╁ %1 璁板垎鏉?%2 杩愯 %3",
    "args0": [
      { "type": "input_value", "name": "PLAYER", "check": "String" },
      { "type": "field_input", "name": "OBJ", "text": "result" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute store result score <鐜╁> <璁板垎鏉跨洰鏍? run <鍛戒护>锛氭妸鍛戒护鐨勮繑鍥炲€煎瓨杩涜鍒嗘澘銆備緥锛氬瓨 /list 鐨勫湪绾夸汉鏁?
  },
  {
    "type": "cb_exec_if_score",
    "message0": "execute 鑻?鐜╁ %1 璁板垎鏉?%2 %3 %4 鍒欒繍琛?%5",
    "args0": [
      { "type": "input_value", "name": "PLAYER", "check": "String" },
      { "type": "field_input", "name": "OBJ", "text": "money" },
      { "type": "field_dropdown", "name": "OP", "options": [["绛変簬", "="], ["澶т簬", ">"], ["澶т簬绛変簬", ">="], ["灏忎簬", "<"], ["灏忎簬绛変簬", "<="]] },
      { "type": "input_value", "name": "VALUE", "check": "Number" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "execute if score <鐜╁> <鐩爣> <姣旇緝绗? <鏁板€? run <鍛戒护>锛氱敤璁板垎鏉垮垎鏁板仛鏉′欢鍒ゆ柇锛堣嫢鎯崇敤瀛楃涓叉暟缁勬浛浠ｈ鍒嗘澘鍒ゆ柇锛岀敤銆屽悕鍗曞寘鍚€嶇Н鏈級"
  },
  {
    "type": "cb_exec_if_array",
    "message0": "execute 鑻ョ帺瀹?%1 鍦ㄥ悕鍗?%2 閲?鍒欒繍琛?%3",
    "args0": [
      { "type": "input_value", "name": "PLAYER", "check": "String" },
      { "type": "field_input", "name": "KEY", "text": "鍚嶅崟1" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 200,
    "tooltip": "鑻ユ寚瀹氱帺瀹跺悕鍦ㄥ瓧绗︿覆鏁扮粍锛堝悕鍗曪級閲岋紝鍒欒繍琛屽懡浠も€斺€旂敤瀛楃涓叉暟缁勫仛鍒ゆ柇锛屾棤闇€璁板垎鏉?
  },
  {
    "type": "cb_array_contains",
    "message0": "鍚嶅崟 %1 鍖呭惈 %2 ?",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鍚嶅崟1" },
      { "type": "input_value", "name": "VALUE", "check": "String" }
    ],
    "output": "Boolean", "colour": 330,
    "tooltip": "瀛楃涓叉暟缁勶紙鍚嶅崟锛夋槸鍚﹀惈鏈夋煇涓€硷紝杩斿洖 true/false锛屽彲鐩存帴鎺?if 绉湪鈥斺€旇繖鏄瓧绗︿覆鏁扮粍鏈€甯歌鐨勩€屽垽鏂€嶇敤娉?
  },
  {
    "type": "cb_exec_if_array_value",
    "message0": "execute 鑻ュ悕鍗?%1 鍖呭惈 %2 鍒欒繍琛?%3",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鍚嶅崟1" },
      { "type": "input_value", "name": "VALUE", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "鑻ュ瓧绗︿覆鏁扮粍锛堝悕鍗曪級閲屽惈鏈夋寚瀹氬€硷紝鍒欒繍琛屽懡浠も€斺€旈€氱敤鐗堬紝鍊间笉闄愮帺瀹跺悕銆傜敤瀛楃涓叉暟缁勫仛鍒ゆ柇锛屾棤闇€璁板垎鏉?
  },
  {
    "type": "cb_exec_unless_array",
    "message0": "execute 鑻ュ悕鍗?%1 涓嶅寘鍚?%2 鍒欒繍琛?%3",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鍚嶅崟1" },
      { "type": "input_value", "name": "VALUE", "check": "String" },
      { "type": "input_value", "name": "CMD", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "鑻ュ瓧绗︿覆鏁扮粍锛堝悕鍗曪級閲屼笉鍚湁鎸囧畾鍊硷紝鍒欒繍琛屽懡浠も€斺€斿瓧绗︿覆鏁扮粍鍋氬弽鍚戝垽鏂紝鏇夸唬璁板垎鏉?
  },
  {
    "type": "cb_exec_for_each_array",
    "message0": "瀵瑰悕鍗?%1 涓瘡涓厓绱?瀛樺叆鍙橀噺 %2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "鍚嶅崟1" },
      { "type": "field_input", "name": "VAR", "text": "鍏冪礌" }
    ],
    "message1": "鎵ц %1",
    "args1": [{ "type": "input_statement", "name": "DO" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "閬嶅巻瀛楃涓叉暟缁勶紙鍚嶅崟锛夌殑姣忎釜鍏冪礌锛屾妸褰撳墠鍏冪礌瀛樺叆鎸囧畾鍙橀噺鍚庢墽琛屽唴閮ㄧН鏈ㄣ€傚彲鏇夸唬璁板垎鏉块€夋嫨鍣ㄦ壒閲忓鐞嗙帺瀹讹細渚嬪瀵瑰悕鍗曢噷姣忎釜鐜╁ say hello"
  },
  {
    "type": "cb_value_changed",
    "message0": "鍊煎彉鍖? 閿?%1 褰撳墠鍊?%2",
    "args0": [
      { "type": "field_input", "name": "KEY", "text": "myKey" },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "output": "Boolean", "colour": 230,
    "tooltip": "閫氱敤杈规部妫€娴嬶細褰撱€屽綋鍓嶅€笺€嶄笌涓婃鐢ㄥ悓涓€涓€岄敭銆嶈皟鐢ㄦ椂鐨勮褰曚笉鍚屾墠杩斿洖鐪熴€傞€傚悎鎸夐挳鍘绘姈/鐘舵€佸彉鍖栫洃鎺р€斺€旀寜閽病寮硅捣鏉ヤ笉浼氳閲嶅璇嗗埆绗簩娆°€傞敭鐢ㄥ瓧绗︿覆锛屼笉鍚岀洃鎺у璞＄敤涓嶅悓鍚嶅瓧"
  },
  {
    "type": "cb_cout",
    "message0": "杈撳嚭鍒?%1 寮哄害 %2",
    "args0": [
      { "type": "field_dropdown", "name": "CHANNEL", "options": CHANNELS },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 160,
    "tooltip": "鍚戞煇闈㈣緭鍑虹孩鐭冲己搴?
  },
  {
    "type": "cb_cout_all",
    "message0": "鍚戞墍鏈夐潰杈撳嚭 %1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "Number" }],
    "previousStatement": null, "nextStatement": null, "colour": 160,
    "tooltip": "鍚戞墍鏈?涓潰鍚屾椂杈撳嚭鐩稿悓寮哄害"
  },
  {
    "type": "cb_debug_inputs",
    "message0": "璋冭瘯: 鎵撳嵃鎵€鏈夎緭鍏ラ€氶亾",
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "鍦ㄨ亰澶╂鎵撳嵃 6 涓柟鍚戝綋鍓嶇殑绾㈢煶杈撳叆寮哄害锛岀敤浜庣‘璁ゆ媺鏉?鍘嬪姏鏉垮埌搴曟帴鍦ㄥ摢涓€闈紙鎺掗櫎鑷韩杈撳嚭鍙嶉锛?
  },

  // ========== 鍙橀噺 ==========
  {
    "type": "cb_var_get",
    "message0": "鍙橀噺 %1",
    "args0": [{ "type": "field_input", "name": "NAME", "text": "x" }],
    "output": "Number", "colour": 330
  },
  {
    "type": "cb_var_decl",
    "message0": "瀹氫箟 int %1 = %2",
    "args0": [
      { "type": "field_input", "name": "NAME", "text": "x" },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330
  },
  {
    "type": "cb_assign",
    "message0": "璧嬪€?%1 = %2",
    "args0": [
      { "type": "field_input", "name": "NAME", "text": "x" },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330
  },

  // ========== 閫昏緫 / 浣嶈繍绠?==========
  {
    "type": "cb_negate",
    "message0": "鍙栧弽 %1",
    "args0": [{ "type": "field_dropdown", "name": "OP",
      "options": [["閫昏緫闈?!", "NOT"], ["鎸変綅鍙栧弽 ~", "BNOT"]] }],
    "output": "Number", "colour": 210,
    "tooltip": "閫昏緫闈?!x锛?鈫?锛夋垨鎸変綅鍙栧弽 ~x"
  },
  {
    "type": "cb_bitwise",
    "message0": "%1 %2 %3",
    "args0": [
      { "type": "input_value", "name": "A", "check": "Number" },
      { "type": "field_dropdown", "name": "OP", "options": [
        ["鎸変綅涓?&", "&"], ["鎸変綅鎴?|", "|"], ["鎸変綅寮傛垨 ^", "^"],
        ["宸︾Щ <<", "<<"], ["鍙崇Щ >>", ">>"], ["鏃犵鍙峰彸绉?>>>", ">>>"] ] },
      { "type": "input_value", "name": "B", "check": "Number" }
    ],
    "output": "Number", "colour": 210,
    "tooltip": "浣嶈繍绠?
  },
  {
    "type": "cb_modulo",
    "message0": "%1 mod %2",
    "args0": [
      { "type": "input_value", "name": "A", "check": "Number" },
      { "type": "input_value", "name": "B", "check": "Number" }
    ],
    "output": "Number", "colour": 210,
    "tooltip": "鍙栨ā锛堟眰浣欐暟锛?
  },

  // ========== 寰幆 / 鎺у埗娴?==========
  {
    "type": "cb_for",
    "message0": "寰幆 %1 = %2 .. %3",
    "args0": [
      { "type": "field_input", "name": "VAR", "text": "i" },
      { "type": "input_value", "name": "FROM", "check": "Number" },
      { "type": "input_value", "name": "TO", "check": "Number" }
    ],
    "message1": "鍋?%1",
    "args1": [{ "type": "input_statement", "name": "DO" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "for 寰幆锛氫粠璧峰鍊煎埌缁撴潫鍊煎弽澶嶆墽琛?
  },
  {
    "type": "cb_while",
    "message0": "褰?%1 鍒欏惊鐜?,
    "args0": [{ "type": "input_value", "name": "COND", "check": "Boolean" }],
    "message1": "鍋?%1",
    "args1": [{ "type": "input_statement", "name": "DO" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "while 寰幆锛氭潯浠朵负鐪熸椂鍙嶅鎵ц"
  },
  {
    "type": "cb_loop_forever",
    "message0": "姘镐箙寰幆",
    "message1": "鍋?%1",
    "args1": [{ "type": "input_statement", "name": "DO" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "姘镐箙寰幆锛氭棤鏉′欢鍙嶅鎵ц锛坵hile(true)锛夈€備細涓€鐩磋繍琛屼笉鍋滄锛涘惊鐜綋鍐呭缓璁姞\"绛夊緟\"绉湪璁╁嚭CPU锛屽惁鍒欎細鍗犳弧涓€涓狢PU鏍稿績"
  },
  {
    "type": "cb_do_while",
    "message0": "鍋?%1",
    "args0": [{ "type": "input_statement", "name": "DO" }],
    "message1": "鐩村埌 %1 涓哄亣",
    "args1": [{ "type": "input_value", "name": "COND", "check": "Boolean" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "do-while锛氬厛鎵ц涓€娆★紝鍐嶅垽鏂潯浠?
  },
  {
    "type": "cb_every",
    "message0": "姣?%1 鍒?,
    "args0": [{ "type": "input_value", "name": "N", "check": "Number" }],
    "message1": "鍋?%1",
    "args1": [{ "type": "input_statement", "name": "DO" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "姣?N tick 鎵ц涓€娆★紙瀹氭椂鍣級"
  },
  {
    "type": "cb_sleep_ticks",
    "message0": "绛夊緟 %1 鍒?,
    "args0": [{ "type": "input_value", "name": "N", "check": "Number" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "鍗忎綔寮忓欢鏃讹細璺宠繃鎺ヤ笅鏉?N 涓?tick锛堜笉鍗℃父鎴忥級銆? 鍒烩増50ms"
  },
  {
    "type": "cb_sleep_sec",
    "message0": "绛夊緟 %1 绉?,
    "args0": [{ "type": "input_value", "name": "N", "check": "Number" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "绛夊緟 N 绉掞紙瀹為檯鎹㈢畻涓?N脳20 tick锛夈€? 绉?20 鍒?
  },
  {
    "type": "cb_sleep_ms",
    "message0": "绛夊緟 %1 姣",
    "args0": [{ "type": "input_value", "name": "N", "check": "Number" }],
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "绛夊緟 N 姣锛堟渶浣?1 tick鈮?0ms锛夈€傜敤浜庣簿纭煭寤舵椂"
  },
  {
    "type": "cb_break",
    "message0": "璺冲嚭寰幆",
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "break锛氳烦鍑烘渶杩戠殑 for/while 寰幆"
  },
  {
    "type": "cb_continue",
    "message0": "缁х画涓嬩竴娆″惊鐜?,
    "previousStatement": null, "nextStatement": null, "colour": 120,
    "tooltip": "continue锛氳烦杩囨湰娆″惊鐜墿浣欓儴鍒嗭紝杩涘叆涓嬩竴娆¤凯浠?
  },

  // ========== 鏁板 ==========
  {
    "type": "cb_math1",
    "message0": "%1 %2",
    "args0": [
      { "type": "field_dropdown", "name": "FN", "options": [
        ["abs 缁濆鍊?, "abs"], ["sqrt 寮€鏂?, "sqrt"], ["cbrt 绔嬫柟鏍?, "cbrt"],
        ["sin 姝ｅ鸡", "sin"], ["cos 浣欏鸡", "cos"], ["tan 姝ｅ垏", "tan"],
        ["asin 鍙嶆寮?, "asin"], ["acos 鍙嶄綑寮?, "acos"], ["atan 鍙嶆鍒?, "atan"],
        ["floor 鍚戜笅鍙栨暣", "floor"], ["ceil 鍚戜笂鍙栨暣", "ceil"],
        ["round 鍥涜垗浜斿叆", "round"], ["log 鑷劧瀵规暟", "log"], ["log10 甯哥敤瀵规暟", "log10"],
        ["exp e鐨勫箓", "exp"], ["toRadians 搴︹啋寮у害", "toRadians"], ["toDegrees 寮у害鈫掑害", "toDegrees"],
        ["sign 绗﹀彿(-1/0/1)", "sign"] ] },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "output": "Number", "colour": 230,
    "tooltip": "Math.<鍑芥暟>(x)"
  },
  {
    "type": "cb_math2",
    "message0": "%1(%2, %3)",
    "args0": [
      { "type": "field_dropdown", "name": "FN", "options": [
        ["pow 骞?, "pow"], ["min 杈冨皬", "min"], ["max 杈冨ぇ", "max"],
        ["hypot 鏂滆竟", "hypot"], ["atan2 鏋佽", "atan2"],
        ["copySign 澶嶅埗绗﹀彿", "copySign"], ["IEEEremainder IEEE浣欐暟", "IEEEremainder"] ] },
      { "type": "input_value", "name": "A", "check": "Number" },
      { "type": "input_value", "name": "B", "check": "Number" }
    ],
    "output": "Number", "colour": 230,
    "tooltip": "Math.<鍑芥暟>(a, b)"
  },
  {
    "type": "cb_math3",
    "message0": "闄愬埗鑼冨洿(%1, %2, %3)",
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
    "message0": "闅忔満灏忔暟(0~1)",
    "output": "Number", "colour": 230,
    "tooltip": "Math.random()锛?(鍚?~1(涓嶅惈)"
  },
  {
    "type": "cb_random_int",
    "message0": "闅忔満鏁存暟(%1 ~ %2)",
    "args0": [
      { "type": "input_value", "name": "MIN", "check": "Number" },
      { "type": "input_value", "name": "MAX", "check": "Number" }
    ],
    "output": "Number", "colour": 230,
    "tooltip": "杩斿洖 [min, max] 鑼冨洿鍐呯殑闅忔満鏁存暟"
  },

  // ========== 涓夊厓/閫昏緫澧炲己 ==========
  {
    "type": "cb_ternary",
    "message0": "鑻?%1 鍒?%2 鍚﹀垯 %3",
    "args0": [
      { "type": "input_value", "name": "COND", "check": "Boolean" },
      { "type": "input_value", "name": "THEN", "check": null },
      { "type": "input_value", "name": "ELSE", "check": null }
    ],
    "output": null, "outputType": "Number", "colour": 210,
    "tooltip": "鏉′欢 ? 鐪熷€?: 鍋囧€?
  },

  // ========== 瀛楃涓?==========
  {
    "type": "cb_text",
    "message0": "鏂囨湰 %1",
    "args0": [{ "type": "field_input", "name": "TEXT", "text": "hello" }],
    "output": "String", "colour": 160,
    "tooltip": "瀛楃涓插父閲?
  },
  {
    "type": "cb_str_length",
    "message0": "瀛楃涓查暱搴?%1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "String" }],
    "output": "Number", "colour": 160,
    "tooltip": "s.length()"
  },
  {
    "type": "cb_str_concat",
    "message0": "鎷兼帴 %1 + %2",
    "args0": [
      { "type": "input_value", "name": "A", "check": "String" },
      { "type": "input_value", "name": "B", "check": "String" }
    ],
    "output": "String", "colour": 160,
    "tooltip": "瀛楃涓叉嫾鎺?
  },
  {
    "type": "cb_str_substring",
    "message0": "鎴彇瀛愪覆 %1 浠庣%2浣?鍙?3涓瓧绗?,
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
    "message0": "鏌ユ壘 %1 鍦?%2 涓綅缃?,
    "args0": [
      { "type": "input_value", "name": "NEEDLE", "check": "String" },
      { "type": "input_value", "name": "HAYSTACK", "check": "String" }
    ],
    "output": "Number", "colour": 160,
    "tooltip": "haystack.indexOf(needle)锛屾壘涓嶅埌杩斿洖 -1"
  },
  {
    "type": "cb_str_contains",
    "message0": "%1 鍖呭惈 %2",
    "args0": [
      { "type": "input_value", "name": "HAYSTACK", "check": "String" },
      { "type": "input_value", "name": "NEEDLE", "check": "String" }
    ],
    "output": "Boolean", "colour": 160,
    "tooltip": "haystack.contains(needle)"
  },
  {
    "type": "cb_str_equals",
    "message0": "%1 绛変簬 %2",
    "args0": [
      { "type": "input_value", "name": "A", "check": "String" },
      { "type": "input_value", "name": "B", "check": "String" }
    ],
    "output": "Boolean", "colour": 160,
    "tooltip": "a.equals(b)"
  },
  {
    "type": "cb_str_replace",
    "message0": "鏇挎崲 %1 涓?%2 涓?%3",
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
    "message0": "鍘婚灏剧┖鏍?%1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "String" }],
    "output": "String", "colour": 160,
    "tooltip": "s.trim()"
  },
  {
    "type": "cb_str_upper",
    "message0": "杞ぇ鍐?%1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "String" }],
    "output": "String", "colour": 160,
    "tooltip": "s.toUpperCase()"
  },
  {
    "type": "cb_str_lower",
    "message0": "杞皬鍐?%1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "String" }],
    "output": "String", "colour": 160,
    "tooltip": "s.toLowerCase()"
  },
  {
    "type": "cb_str_charat",
    "message0": "鍙栫 %2 涓瓧绗?of %1",
    "args0": [
      { "type": "input_value", "name": "STR", "check": "String" },
      { "type": "input_value", "name": "INDEX", "check": "Number" }
    ],
    "output": "String", "colour": 160,
    "tooltip": "String.valueOf(s.charAt(index))"
  },
  {
    "type": "cb_num_to_str",
    "message0": "鏁板瓧杞枃鏈?%1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "Number" }],
    "output": "String", "colour": 160,
    "tooltip": "String.valueOf(x)"
  },
  {
    "type": "cb_str_to_num",
    "message0": "鏂囨湰杞暟瀛?%1",
    "args0": [{ "type": "input_value", "name": "VALUE", "check": "String" }],
    "output": "Number", "colour": 160,
    "tooltip": "Double.parseDouble(s)"
  },

  // ========== 绫诲瀷杞崲 ==========
  {
    "type": "cb_cast",
    "message0": "杞崲涓?1 ( %2 )",
    "args0": [
      { "type": "field_dropdown", "name": "TYPE", "options": [
        ["int 鏁存暟", "int"], ["long 闀挎暣鏁?, "long"],
        ["double 娴偣", "double"], ["float 鍗曠簿搴?, "float"],
        ["boolean 甯冨皵", "boolean"], ["String 瀛楃涓?, "String"] ] },
      { "type": "input_value", "name": "VALUE", "check": null }
    ],
    "output": "Number", "colour": 330,
    "tooltip": "(绫诲瀷)鍊?鈥?寮哄埗绫诲瀷杞崲"
  },

  // ========== 鐘舵€?/ 璁℃椂 ==========
  {
    "type": "cb_state_get",
    "message0": "璇诲彇鐘舵€?%1",
    "args0": [{ "type": "field_input", "name": "NAME", "text": "t" }],
    "output": "Number", "colour": 290,
    "tooltip": "璇诲彇璺?tick 鎸佷箙鍖栫殑鏁存暟"
  },
  {
    "type": "cb_state_set",
    "message0": "淇濆瓨鐘舵€?%1 = %2",
    "args0": [
      { "type": "field_input", "name": "NAME", "text": "t" },
      { "type": "input_value", "name": "VALUE", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 290,
    "tooltip": "鍐欏叆璺?tick 鎸佷箙鍖栫殑鏁存暟"
  },
  {
    "type": "cb_tick",
    "message0": "褰撳墠娓告垙鍒?,
    "output": "Number", "colour": 160,
    "tooltip": "onTick 浼犲叆鐨?tick 鍙傛暟锛? 绉?20 鍒?
  },
  {
    "type": "cb_seconds",
    "message0": "宸茶繍琛岀鏁?,
    "output": "Number", "colour": 160,
    "tooltip": "tick / 20 鈮?宸茶繍琛岀殑绉掓暟"
  },

  // ========== 鑷畾涔夎繃绋嬶紙鍑芥暟锛?=========
  {
    "type": "cb_procedure_def",
    "message0": "瀹氫箟杩囩▼ %1 鍙傛暟鍚?鍙€? %2",
    "args0": [
      { "type": "field_input", "name": "NAME", "text": "鎴戠殑杩囩▼" },
      { "type": "field_input", "name": "PARAM", "text": "x" }
    ],
    "message1": "鍋?%1",
    "args1": [{ "type": "input_statement", "name": "BODY" }],
    "previousStatement": null, "nextStatement": null, "colour": 350,
    "tooltip": "瀹氫箟涓€涓彲澶嶇敤鐨勮嚜瀹氫箟杩囩▼锛堢被浼煎嚱鏁帮級銆傚弬鏁板悕鐣欑┖ = 鏃犲弬鏁般€傚湪杩囩▼浣撳唴鐢ㄣ€屽彉閲?<鍙傛暟鍚?銆嶅紩鐢ㄤ紶鍏ョ殑鍊笺€?
  },
  {
    "type": "cb_procedure_call",
    "message0": "璋冪敤杩囩▼ %1 浼犲叆 %2",
    "args0": [
      { "type": "field_input", "name": "NAME", "text": "鎴戠殑杩囩▼" },
      { "type": "input_value", "name": "ARG", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 350,
    "tooltip": "璋冪敤涔嬪墠鐢ㄣ€屽畾涔夎繃绋嬨€嶅垱寤虹殑鍚屽悕杩囩▼锛屽苟浼犲叆涓€涓暟鍊间綔涓鸿繃绋嬪弬鏁般€?
  },

  // ========== 瀵煎叆搴擄紙鎵╁厖鍒?~100 涓璁撅級==========
  {
    "type": "cb_import_preset",
    "message0": "瀵煎叆搴?%1",
    "args0": [{ "type": "field_dropdown", "name": "LIB", "options": [
      // ---- java.lang锛堝熀纭€锛岄儴鍒嗘湰灏卞彲涓嶇敤import浣嗕繚鐣欐柟渚匡級----
      ["java.lang.String 瀛楃涓?, "java.lang.String"],
      ["java.lang.Math 鏁板", "java.lang.Math"],
      ["java.lang.System 绯荤粺", "java.lang.System"],
      ["java.lang.Class 绫诲弽灏?, "java.lang.Class"],
      ["java.lang.Thread 绾跨▼", "java.lang.Thread"],
      ["java.lang.Runtime 杩愯鏃?, "java.lang.Runtime"],
      ["java.lang.Object 鍩虹瀵硅薄", "java.lang.Object"],
      ["java.lang.Integer 鏁存暟鍖呰", "java.lang.Integer"],
      ["java.lang.Long 闀挎暣鏁板寘瑁?, "java.lang.Long"],
      ["java.lang.Double 娴偣鍖呰", "java.lang.Double"],
      ["java.lang.Boolean 甯冨皵鍖呰", "java.lang.Boolean"],
      ["java.lang.Character 瀛楃鍖呰", "java.lang.Character"],
      ["java.lang.StringBuilder 瀛椾覆鏋勫缓", "java.lang.StringBuilder"],
      ["java.lang.StringBuffer 绾跨▼瀹夊瓧涓?, "java.lang.StringBuffer"],
      ["java.lang.Throwable 寮傚父鍩虹被", "java.lang.Throwable"],
      ["java.lang.Exception 閫氱敤寮傚父", "java.lang.Exception"],
      ["java.lang.Runnable 鍙繍琛?, "java.lang.Runnable"],
      // ---- java.util锛堥泦鍚?宸ュ叿锛?---
      ["java.util.ArrayList 鍔ㄦ€佹暟缁?, "java.util.ArrayList"],
      ["java.util.HashMap 閿€艰〃", "java.util.HashMap"],
      ["java.util.HashSet 闆嗗悎", "java.util.HashSet"],
      ["java.util.LinkedList 閾捐〃", "java.util.LinkedList"],
      ["java.util.TreeMap 鏈夊簭鏄犲皠", "java.util.TreeMap"],
      ["java.util.TreeSet 鏈夊簭闆嗗悎", "java.util.TreeSet"],
      ["java.util.Hashtable 鍝堝笇琛?绾跨▼瀹?", "java.util.Hashtable"],
      ["java.util.Vector 鍚戦噺(绾跨▼瀹?", "java.util.Vector"],
      ["java.util.Stack 鏍?, "java.util.Stack"],
      ["java.util.PriorityQueue 浼樺厛闃熷垪", "java.util.PriorityQueue"],
      ["java.util.Arrays 鏁扮粍宸ュ叿", "java.util.Arrays"],
      ["java.util.Collections 闆嗗悎宸ュ叿", "java.util.Collections"],
      ["java.util.Objects 瀵硅薄宸ュ叿", "java.util.Objects"],
      ["java.util.Optional 鍙€夊€?, "java.util.Optional"],
      ["java.util.List 鍒楄〃鎺ュ彛", "java.util.List"],
      ["java.util.Map 鏄犲皠鎺ュ彛", "java.util.Map"],
      ["java.util.Set 闆嗗悎鎺ュ彛", "java.util.Set"],
      ["java.util.Queue 闃熷垪鎺ュ彛", "java.util.Queue"],
      ["java.util.Deque 鍙岀闃熷垪", "java.util.Deque"],
      ["java.util.Iterator 杩唬鍣?, "java.util.Iterator"],
      ["java.util.Comparator 姣旇緝鍣?, "java.util.Comparator"],
      ["java.util.Random 闅忔満鏁?, "java.util.Random"],
      ["java.util.Scanner 杈撳叆鎵弿", "java.util.Scanner"],
      ["java.util.UUID 鍞竴ID", "java.util.UUID"],
      ["java.util.Base64 缂栬В鐮?, "java.util.Base64"],
      ["java.util.Date 鏃ユ湡", "java.util.Date"],
      ["java.util.Timer 瀹氭椂鍣?, "java.util.Timer"],
      ["java.util.TimeZone 鏃跺尯", "java.util.TimeZone"],
      ["java.util.Locale 鍦板尯", "java.util.Locale"],
      ["java.util.ResourceBundle 璧勬簮鍖?, "java.util.ResourceBundle"],
      ["java.util.Properties 灞炴€?, "java.util.Properties"],
      ["java.util.BitSet 浣嶉泦", "java.util.BitSet"],
      ["java.util.Observable 瑙傚療鑰呯洰鏍?, "java.util.Observable"],
      ["java.util.Observer 瑙傚療鑰?, "java.util.Observer"],
      // ---- java.util.concurrent锛堝苟鍙戯級----
      ["java.util.concurrent.TimeUnit 鏃堕棿鍗曚綅", "java.util.concurrent.TimeUnit"],
      ["java.util.concurrent.atomic.AtomicInteger 鍘熷瓙鏁存暟", "java.util.concurrent.atomic.AtomicInteger"],
      ["java.util.concurrent.atomic.AtomicLong 鍘熷瓙闀挎暣鏁?, "java.util.concurrent.atomic.AtomicLong"],
      ["java.util.concurrent.atomic.AtomicBoolean 鍘熷瓙甯冨皵", "java.util.concurrent.atomic.AtomicBoolean"],
      ["java.util.concurrent.CountDownLatch 闂ㄩ棭", "java.util.concurrent.CountDownLatch"],
      ["java.util.concurrent.ExecutorService 绾跨▼姹?, "java.util.concurrent.ExecutorService"],
      ["java.util.concurrent.Executors 绾跨▼姹犲伐鍘?, "java.util.concurrent.Executors"],
      ["java.util.concurrent.Future 寮傛缁撴灉", "java.util.concurrent.Future"],
      ["java.util.concurrent.Semaphore 淇″彿閲?, "java.util.concurrent.Semaphore"],
      // ---- java.io锛圛O锛?---
      ["java.io.File 鏂囦欢", "java.io.File"],
      ["java.io.FileInputStream 鏂囦欢杈撳叆娴?, "java.io.FileInputStream"],
      ["java.io.FileOutputStream 鏂囦欢杈撳嚭娴?, "java.io.FileOutputStream"],
      ["java.io.BufferedReader 缂撳啿璇?, "java.io.BufferedReader"],
      ["java.io.BufferedWriter 缂撳啿鍐?, "java.io.BufferedWriter"],
      ["java.io.StringReader 瀛楃涓茶", "java.io.StringReader"],
      ["java.io.StringWriter 瀛楃涓插啓", "java.io.StringWriter"],
      ["java.io.PrintWriter 鎵撳嵃鍐?, "java.io.PrintWriter"],
      ["java.io.InputStream 杈撳叆娴佸熀绫?, "java.io.InputStream"],
      ["java.io.OutputStream 杈撳嚭娴佸熀绫?, "java.io.OutputStream"],
      ["java.io.Reader 璇诲熀绫?, "java.io.Reader"],
      ["java.io.Writer 鍐欏熀绫?, "java.io.Writer"],
      ["java.io.IOException IO寮傚父", "java.io.IOException"],
      // ---- java.nio.file锛圢IO鏂囦欢锛?---
      ["java.nio.file.Files 鏂囦欢宸ュ叿", "java.nio.file.Files"],
      ["java.nio.file.Paths 璺緞宸ュ叿", "java.nio.file.Paths"],
      ["java.nio.file.Path 璺緞鎺ュ彛", "java.nio.file.Path"],
      ["java.nio.file.StandardOpenOption 鎵撳紑閫夐」", "java.nio.file.StandardOpenOption"],
      // ---- java.text锛堟牸寮忓寲锛?---
      ["java.text.SimpleDateFormat 鏃ユ湡鏍煎紡", "java.text.SimpleDateFormat"],
      ["java.text.DecimalFormat 鏁板瓧鏍煎紡", "java.text.DecimalFormat"],
      ["java.text.MessageFormat 娑堟伅鏍煎紡", "java.text.MessageFormat"],
      // ---- java.time锛堟椂闂碅PI锛?---
      ["java.time.LocalDateTime 鏈湴鏃ユ湡鏃堕棿", "java.time.LocalDateTime"],
      ["java.time.LocalDate 鏈湴鏃ユ湡", "java.time.LocalDate"],
      ["java.time.LocalTime 鏈湴鏃堕棿", "java.time.LocalTime"],
      ["java.time.Instant 鏃堕棿鎴?, "java.time.Instant"],
      ["java.time.Duration 鏃堕暱", "java.time.Duration"],
      ["java.time.Period 鍛ㄦ湡", "java.time.Period"],
      ["java.time.format.DateTimeFormatter 鏃堕棿鏍煎紡鍖?, "java.time.format.DateTimeFormatter"],
      // ---- java.math锛堝ぇ鏁帮級----
      ["java.math.BigInteger 澶ф暣鏁?, "java.math.BigInteger"],
      ["java.math.BigDecimal 楂樼簿搴﹀皬鏁?, "java.math.BigDecimal"],
      ["java.MathContext 绮惧害涓婁笅鏂?, "java.math.MathContext"],
      // ---- java.net锛堢綉缁滐級----
      ["java.net.URL 缁熶竴璧勬簮瀹氫綅", "java.net.URL"],
      ["java.net.URI URI鏍囪瘑", "java.net.URI"],
      ["java.net.HttpURLConnection HTTP杩炴帴", "java.net.HttpURLConnection"],
      ["java.net.Socket TCP濂楁帴瀛?, "java.net.Socket"],
      ["java.net.ServerSocket TCP鏈嶅姟绔?, "java.net.ServerSocket"],
      // ---- java.security锛堝畨鍏級----
      ["java.security.MessageDigest 鎽樿绠楁硶", "java.security.MessageDigest"],
      ["java.security.SecureRandom 瀹夊叏闅忔満", "java.security.SecureRandom"],
      // ---- javax.script锛堣剼鏈級----
      ["javax.script.ScriptEngine 鑴氭湰寮曟搸", "javax.script.ScriptEngine"],
      ["javax.script.ScriptEngineManager 寮曟搸绠＄悊", "javax.script.ScriptEngineManager"]
    ] }],
    "previousStatement": null, "nextStatement": null, "colour": 60,
    "tooltip": "甯哥敤 JDK 搴撻璁撅紱閫変腑鍚庡湪涓嬫柟鑷姩鍑虹幇璇ュ簱鐨勬柟娉曞垎绫?
  },
  {
    "type": "cb_import_custom",
    "message0": "瀵煎叆搴?鑷畾涔? %1",
    "args0": [{ "type": "field_input", "name": "LIB", "text": "java.util.Random" }],
    "previousStatement": null, "nextStatement": null, "colour": 60,
    "tooltip": "鑷繁鍐欏畬鏁村寘鍚?绫诲悕"
  },

  // ========== 鎺у埗鍙?/ 鑱婂ぉ妗?==========
  {
    "type": "cb_console_msg",
    "message0": "鑱婂ぉ妗嗘樉绀?%1",
    "args0": [{ "type": "input_value", "name": "TEXT", "check": "String" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "鑱婂ぉ妗嗗彂鏂囧瓧锛堟柟鍦?4鏍硷級銆傞鑹蹭唬鐮侊細搂c绾?搂6閲?搂b闈?搂a缁?搂e榛?搂d绮?搂f鐧?搂7鐏?搂0榛?
  },
  {
    "type": "cb_console_click",
    "message0": "鍙偣鍑婚摼鎺?%1 鈫?%2",
    "args0": [
      { "type": "input_value", "name": "TEXT", "check": "String" },
      { "type": "field_input", "name": "URL", "text": "https://" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "鑱婂ぉ妗嗗彂鍙偣鍑绘枃瀛楋紙鐐规枃瀛楁墦寮€閾炬帴锛屼笉鏄剧ず鍘熷 URL锛夈€?绉掑喎鍗撮槻鍒峰睆"
  },
  {
    "type": "cb_console_sound",
    "message0": "鎾斁闊虫晥 %1",
    "args0": [{ "type": "field_dropdown", "name": "SOUND", "options": [
      ["鐞村０ note_block.harp", "block.note_block.harp"],
      ["閾冨０ note_block.bell", "block.note_block.bell"],
      ["鐢靛嚮 beacon.activate", "block.beacon.activate"],
      ["鐖嗙偢 generic.explode", "entity.generic.explode"],
      ["鍗囩骇 player.levelup", "entity.player.levelup"],
      ["鐐瑰嚮 ui.button.click", "ui.button.click"],
      ["鍠囧彮 goat.horn.call.0", "goat.horn.call.0"],
      ["閾佺牕 anvil.use", "block.anvil.use"],
      ["寮€闂?iron_door.open", "block.iron_door.open"],
      ["鎸夐挳 button.click", "block.button.click"],
      ["鍏抽棬 iron_door.close", "block.iron_door.close"],
      ["韪╄笍 note_block.bass", "block.note_block.bass"],
      ["闄勯瓟鍙?enchant", "block.enchantment_table.use"],
      ["缁忛獙鐞?entity.experience_orb.pickup", "entity.experience_orb.pickup"],
      ["鐏劙 whoosh", "entity.generic.whoosh"],
      ["鐗╁搧鎷捐捣 item.pickup", "item.pickup"]
    ] }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "鎾斁闊虫晥锛堟柟鍦?6鏍煎唴鍙惉锛?
  },
  {
    "type": "cb_console_actionbar",
    "message0": "鐑姏鏍忔樉绀?%1",
    "args0": [{ "type": "input_value", "name": "TEXT", "check": "String" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "鐗╁搧鏍忎笂鏂圭煭鏆傛枃瀛楋紙绾?绉掞級锛屾敮鎸侀鑹蹭唬鐮?
  },
  {
    "type": "cb_console_title",
    "message0": "鏍囬鏍忔樉绀?%1",
    "args0": [{ "type": "input_value", "name": "TEXT", "check": "String" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "灞忓箷涓ぎ鏄剧ず澶ф爣棰樻枃瀛楋紙鍏ㄥ睆鍙锛夛紝鏀寔棰滆壊浠ｇ爜"
  },

  // ========== 闊抽锛堣嚜瀹氫箟鏂囦欢锛?=========
  {
    "type": "cb_audio_play",
    "message0": "鎾斁闊抽 %1 闊抽噺 %2",
    "args0": [
      { "type": "field_input", "name": "FILE", "text": "ding.mp3" },
      { "type": "input_value", "name": "VOL", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 260,
    "tooltip": "浠庡瓨妗ｇ洰褰?res/media/ 涓嬫挱鏀鹃煶棰戞枃浠讹紙mp3/wav/ogg锛夈€傞煶閲?0.0~1.0"
  },
  {
    "type": "cb_audio_stop_all",
    "message0": "鍋滄鎾斁鎵€鏈夐煶棰?,
    "previousStatement": null, "nextStatement": null, "colour": 260,
    "tooltip": "鍋滄璇ヤ唬鐮佹柟鍧楀綋鍓嶆鍦ㄦ挱鏀剧殑鎵€鏈夎嚜瀹氫箟闊抽锛坧layAudio 瑙﹀彂鐨勶級"
  },
  {
    "type": "cb_audio_stop_file",
    "message0": "鍋滄鎾斁闊抽 %1",
    "args0": [
      { "type": "field_input", "name": "FILE", "text": "ding.mp3" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 260,
    "tooltip": "鍋滄璇ヤ唬鐮佹柟鍧楀綋鍓嶆鍦ㄦ挱鏀剧殑鎸囧畾闊抽鏂囦欢锛堟枃浠跺悕椤讳笌 playAudio 涓€鑷达級"
  },

  // ========== 绗簩绐楀彛鐗规晥锛堝攪鑹插彔鍔?/ 绾圭悊 / 閲嶇粯锛?=========
  {
    "type": "cb_set_lip_color",
    "message0": "璁惧攪鑹?R%1 G%2 B%3 A%4",
    "args0": [
      { "type": "input_value", "name": "R", "check": "Number" },
      { "type": "input_value", "name": "G", "check": "Number" },
      { "type": "input_value", "name": "B", "check": "Number" },
      { "type": "input_value", "name": "A", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "璁剧疆绗簩鍘熺敓绐楀彛鐨勫攪鑹插彔鍔犲眰锛?~255 鏁村瀷 RGBA锛孉=0 鍏抽棴鍙犲姞锛夈€傚鎴风渚х敓鏁堬紝澶氫汉鏈?no-op"
  },
  {
    "type": "cb_clear_lip_color",
    "message0": "娓呴櫎鍞囪壊鍙犲姞",
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "娓呴櫎绗簩绐楀彛鐨勫攪鑹插彔鍔犲眰锛堟仮澶嶇函绾圭悊/鑳屾櫙娓叉煋锛?
  },
  {
    "type": "cb_render_second_window",
    "message0": "璇锋眰閲嶇粯绗簩绐楀彛",
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "璇锋眰绗簩鍘熺敓绐楀彛绔嬪嵆閲嶇粯锛堝綋鍓嶆瘡甯ц嚜鍔ㄩ┍鍔紝姝ょН鏈ㄩ鐣欎綔鎸夐渶閲嶇粯鍏ュ彛锛?
  },
  {
    "type": "cb_set_second_window_source",
    "message0": "绗簩绐楀彛鏄剧ず: %1",
    "args0": [
      { "type": "input_value", "name": "SRC", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "鍒囨崲绗簩绐楀彛鏄剧ず婧愶細'blocks'=鏂瑰潡璐村浘闆?/ 'ui'=鑳屽寘UI鍏冪礌 / 'screenshot'=涓荤敾闈紙鍗犱綅锛?
  },
  // ========== 鍙厤缃浜岀獥鍙ｏ紙澶氱獥鍙?+ 鑷畾涔夊ぇ灏?浣嶇疆/鍏ㄥ睆/鍙叧闂級==========
  {
    "type": "cb_create_configurable_window",
    "message0": "鍒涘缓绐楀彛 %1 瀹?2 楂?3 x%4 y%5 鍙叧闂?6 鍙叏灞?7 鍙缉鏀?8",
    "args0": [
      { "type": "input_value", "name": "ID", "check": "String" },
      { "type": "input_value", "name": "W", "check": "Number" },
      { "type": "input_value", "name": "H", "check": "Number" },
      { "type": "input_value", "name": "X", "check": "Number" },
      { "type": "input_value", "name": "Y", "check": "Number" },
      { "type": "input_value", "name": "CLOSABLE", "check": "Boolean" },
      { "type": "input_value", "name": "FULLSCREEN", "check": "Boolean" },
      { "type": "input_value", "name": "RESIZABLE", "check": "Boolean" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "output": "String",
    "tooltip": "鍒涘缓涓€涓彲閰嶇疆鐨勭浜屽師鐢熺獥鍙ｏ紙鐙珛浜庡唴缃?400x300 绐楀彛锛夛紝鍙澶у皬/浣嶇疆/鏄惁鍙叧闂?鍙叏灞?鍙缉鏀俱€傝繑鍥炵獥鍙?id锛堥噸澶?id 鎴栧け璐ヨ繑鍥?\"\"锛夈€?
  },
  {
    "type": "cb_resize_configurable_window",
    "message0": "缂╂斁绐楀彛 %1 鍒?瀹?2 楂?3",
    "args0": [
      { "type": "input_value", "name": "ID", "check": "String" },
      { "type": "input_value", "name": "W", "check": "Number" },
      { "type": "input_value", "name": "H", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "鏀瑰彉鍙厤缃浜岀獥鍙ｇ殑灏哄锛堢珛鍗崇敓鏁堬級銆?
  },
  {
    "type": "cb_toggle_configurable_fullscreen",
    "message0": "鍒囨崲绐楀彛 %1 鍏ㄥ睆/绐楀彛鍖?,
    "args0": [
      { "type": "input_value", "name": "ID", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "鍒囨崲鍙厤缃浜岀獥鍙ｅ叏灞?绐楀彛鍖栵紙浠呭垱寤烘椂 fullscreenCap=true 鎵嶇敓鏁堬級銆?
  },
  {
    "type": "cb_set_configurable_window_color",
    "message0": "璁剧獥鍙?%1 鑳屾櫙鑹?R%2 G%3 B%4 A%5",
    "args0": [
      { "type": "input_value", "name": "ID", "check": "String" },
      { "type": "input_value", "name": "R", "check": "Number" },
      { "type": "input_value", "name": "G", "check": "Number" },
      { "type": "input_value", "name": "B", "check": "Number" },
      { "type": "input_value", "name": "A", "check": "Number" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "璁剧疆鍙厤缃浜岀獥鍙ｈ儗鏅壊锛?~1 娴偣 RGBA锛孉=0 鍏ㄩ€忔槑锛夈€?
  },
  {
    "type": "cb_close_configurable_window",
    "message0": "鍏抽棴绐楀彛 %1",
    "args0": [
      { "type": "input_value", "name": "ID", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "tooltip": "涓诲姩鍏抽棴骞堕攢姣佸彲閰嶇疆绗簩绐楀彛锛堜笌 脳 鎸夐挳绛夋晥锛屾€绘槸鍏佽锛夈€?
  },
  {
    "type": "cb_has_configurable_window",
    "message0": "绐楀彛 %1 瀛樺湪?",
    "args0": [
      { "type": "input_value", "name": "ID", "check": "String" }
    ],
    "previousStatement": null, "nextStatement": null, "colour": 330,
    "output": "Boolean",
    "tooltip": "鏌ヨ鏌愬彲閰嶇疆绗簩绐楀彛鏄惁杩樻椿鐫€锛堝凡鍏抽棴/鏈垱寤鸿繑鍥?false锛夈€?
  },
  // ========== 鍛戒护锛堝懡浠ゆ柟鍧楀紡锛?=========
  {
    "type": "cb_command",
    "message0": "鎵ц鍛戒护 %1",
    "args0": [{ "type": "input_value", "name": "CMD", "check": "String" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "鎵ц涓€鏉?Minecraft 鍛戒护锛堝懡浠ゆ柟鍧楁潈闄愮瓑绾?2锛屼綅缃?鏂瑰潡涓績锛夈€傚锛歴ay Hello銆乬ive @s diamond 1"
  },

  // ========== 鍛戒护绉湪锛堝浘褰㈠寲 鈫?鍛戒护瀛楃涓诧級==========
  // ===== 鐩爣閫夋嫨鍣紙鍏叡涓嬫媺锛孈s/@a/@e/@p/@r锛?=====
  // ===== 鐗╁搧涓嬫媺锛坓ive锛?=====
  // ===== 瀹炰綋涓嬫媺锛坰ummon锛?=====
  // ===== 鏁堟灉涓嬫媺锛坋ffect锛?=====
  // ===== 鏂瑰潡涓嬫媺锛坰etblock/fill锛?=====
  { "type": "cb_cmd_give", "message0": "缁欎簣 %1 鐗╁搧 %2 鏁伴噺 %3",
    "args0": [
      { "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET },
      { "type": "field_dropdown", "name": "ITEM", "options": CMD_ITEMS },
      { "type": "field_input", "name": "COUNT", "text": "1" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/give <鐩爣> <鐗╁搧> <鏁伴噺>" },
  { "type": "cb_cmd_tp", "message0": "浼犻€?%1 鍒?%2 %3 %4",
    "args0": [
      { "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET },
      { "type": "field_input", "name": "X", "text": "~" },
      { "type": "field_input", "name": "Y", "text": "~" },
      { "type": "field_input", "name": "Z", "text": "~" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/tp <鐩爣> <x> <y> <z>锛垀 鐩稿銆乛 灞€閮級" },
  { "type": "cb_cmd_say", "message0": "璇?%1",
    "args0": [{ "type": "field_input", "name": "MSG", "text": "Hello" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/say <娑堟伅>" },
  { "type": "cb_cmd_summon", "message0": "鍙敜 %1 浜?%2 %3 %4",
    "args0": [
      { "type": "field_dropdown", "name": "ENTITY", "options": CMD_ENTITIES },
      { "type": "field_input", "name": "X", "text": "~" },
      { "type": "field_input", "name": "Y", "text": "~" },
      { "type": "field_input", "name": "Z", "text": "~" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/summon <瀹炰綋> <x> <y> <z>" },
  { "type": "cb_cmd_effect", "message0": "鏁堟灉 缁欎簣 %1 %2 鎸佺画 %3 绉?绛夌骇 %4",
    "args0": [
      { "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET },
      { "type": "field_dropdown", "name": "EFFECT", "options": CMD_EFFECTS },
      { "type": "field_input", "name": "DURATION", "text": "30" },
      { "type": "field_input", "name": "AMP", "text": "0" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/effect give <鐩爣> <鏁堟灉> <绉? <绛夌骇>" },
  { "type": "cb_cmd_setblock", "message0": "鏀炬柟鍧?%1 浜?%2 %3 %4",
    "args0": [
      { "type": "field_dropdown", "name": "BLOCK", "options": CMD_BLOCKS },
      { "type": "field_input", "name": "X", "text": "~" },
      { "type": "field_input", "name": "Y", "text": "~" },
      { "type": "field_input", "name": "Z", "text": "~" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/setblock <x> <y> <z> <鏂瑰潡>" },
  { "type": "cb_cmd_fill", "message0": "濉厖 %1 %2 %3 鍒?%4 %5 %6 鐢?%7",
    "args0": [
      { "type": "field_input", "name": "X1", "text": "0" },
      { "type": "field_input", "name": "Y1", "text": "0" },
      { "type": "field_input", "name": "Z1", "text": "0" },
      { "type": "field_input", "name": "X2", "text": "5" },
      { "type": "field_input", "name": "Y2", "text": "0" },
      { "type": "field_input", "name": "Z2", "text": "5" },
      { "type": "field_dropdown", "name": "BLOCK", "options": CMD_BLOCKS }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/fill <x1> <y1> <z1> <x2> <y2> <z2> <鏂瑰潡>" },
  { "type": "cb_cmd_kill", "message0": "鍑绘潃 %1",
    "args0": [{ "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/kill <鐩爣>" },
  { "type": "cb_cmd_gamemode", "message0": "娓告垙妯″紡 %1 %2",
    "args0": [
      { "type": "field_dropdown", "name": "MODE", "options": [
        ["鐢熷瓨", "survival"], ["鍒涢€?, "creative"], ["鍐掗櫓", "adventure"], ["鏃佽", "spectator"]
      ]},
      { "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/gamemode <妯″紡> <鐩爣>" },
  { "type": "cb_cmd_time", "message0": "鏃堕棿璁句负 %1",
    "args0": [{ "type": "field_dropdown", "name": "TIME", "options": [
      ["鐧藉ぉ", "day"], ["涓崍", "noon"], ["澶滄櫄", "night"], ["鍗堝", "midnight"], ["鏃ュ嚭", "0"], ["鏃ヨ惤", "13000"]
    ]}],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/time set <鍊?" },
  { "type": "cb_cmd_weather", "message0": "澶╂皵 %1",
    "args0": [{ "type": "field_dropdown", "name": "WEATHER", "options": [
      ["鏅存湕", "clear"], ["涓嬮洦", "rain"], ["闆锋毚", "thunder"]
    ]}],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/weather <绫诲瀷>" },
  { "type": "cb_cmd_title", "message0": "鏍囬 %1 鏄剧ず %2",
    "args0": [
      { "type": "field_dropdown", "name": "TARGET", "options": CMD_TARGET },
      { "type": "field_input", "name": "MSG", "text": "Hello World" }
    ], "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "/title <鐩爣> title <JSON鏂囨湰>" },
  { "type": "cb_cmd_raw", "message0": "鍘熷鍛戒护 %1",
    "args0": [{ "type": "field_input", "name": "CMD", "text": "say Hello" }],
    "previousStatement": null, "nextStatement": null, "colour": 45,
    "tooltip": "鐩存帴杈撳叆瀹屾暣鍛戒护鏂囨湰" }
]);

// ===== 鐢熸垚鍣細Java =====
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

/** 鍙栧瓧绗︿覆鍨嬭緭鍏ョ殑浠ｇ爜锛屾病鎺ヤ笢瑗挎椂鐢ㄧ┖瀛楃涓插瓧闈㈤噺銆?*/
function cbStrCode(block, name) {
  var c = javaGenerator.valueToCode(block, name, JAVA_ORDER.NONE);
  return (c === null || c === "" || c === undefined) ? '""' : c;
}

/** 鍙?field_input 閲岀殑鍚嶅崟/閿悕锛屽苟杞箟鎴?Java 瀛楃涓插瓧闈㈤噺锛堟敮鎸佷腑鏂囷級銆?*/
function cbKey(block, name) {
  var raw = block.getFieldValue(name);
  if (raw === null || raw === undefined) raw = "";
  return '"' + String(raw).replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
}

javaGenerator.forBlock = {
  "math_number": function (block) {
    return [String(block.getFieldValue("NUM")), JAVA_ORDER.ATOMIC];
  },

  // ----- 杈撳叆/杈撳嚭 -----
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

  // ----- 瀛楃涓叉暟缁勶紙涓€缁达級-----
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

  // ----- 瀛楃涓蹭簩缁存暟缁?-----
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

  // ----- 鐜╁ -----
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

  // ----- execute 鏉′欢鍒ゆ柇锛堝甫杩斿洖鍊硷級-----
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

  // ----- 璁板垎鏉胯鍐?-----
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

  // ----- execute 鏉′欢鍛戒护锛堢嫭绔嬫澘鍧楋紝涓撳仛鍒ゆ柇锛?----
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
  "cb_exec_if_array": function (block) {
    var key = '"' + (block.getFieldValue("KEY") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
    var p = cbStrCode(block, "PLAYER");
    var cmd = cbStrCode(block, "CMD");
    return 'if (ctx.arrayFind(' + key + ', ' + p + ') >= 0) { ctx.executeCommand(' + cmd + '); }\n';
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
  "cb_exec_for_each_array": function (block) {
    var key = '"' + (block.getFieldValue("KEY") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"') + '"';
    var varName = block.getFieldValue("VAR") || "鍏冪礌";
    var branch = javaGenerator.statementToCode(block, "DO");
    return 'for (int _i = 0; _i < ctx.arraySize(' + key + '); _i++) { String ' + varName + ' = ctx.arrayGet(' + key + ', _i);\n' + branch + '}\n';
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

  // ----- 鍙橀噺锛堝０鏄庝负绫诲瓧娈碉紝璺ㄤ綔鐢ㄥ煙鍙锛?----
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

  // ----- 閫昏緫 / 浣嶈繍绠?-----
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

  // ----- 寰幆 / 鎺у埗娴?-----
  "cb_for": function (block) {
    var vr = block.getFieldValue("VAR");
    var from = javaGenerator.valueToCode(block, "FROM", JAVA_ORDER.ATOMIC) || "0";
    var to = javaGenerator.valueToCode(block, "TO", JAVA_ORDER.ATOMIC) || "0";
    var body = javaGenerator.statementToCode(block, "DO");
    return "for (int " + vr + " = (int)(" + from + "); " + vr + " < (int)(" + to + "); " + vr + "++) {\n" + body + "}\n";
  },
  /**
   * while 寰幆锛氭潯浠朵负鐪熸椂鎸佺画鎵ц body锛堝湪褰撳墠鍚庡彴绾跨▼鐪熷惊鐜紝涓嶆瘡 tick 閲嶅叆锛夈€?
   * 鑻ュ惊鐜綋鍐呮棤寤舵椂锛屽缓璁姞"绛夊緟 N 鍒?绉湪璁╁嚭 CPU锛屽惁鍒欏崰鐢ㄧ嚎绋嬩細瀵艰嚧鐪嬮棬鐙楄秴鏃讹紙10绉掞級銆?
   * 琚噸杞?涓柇鏃朵細鑷姩閫€鍑恒€?
   */
  "cb_while": function (block) {
    var cond = javaGenerator.valueToCode(block, "COND", JAVA_ORDER.NONE) || "true";
    var body = javaGenerator.statementToCode(block, "DO");
    return "while (" + cond + ") {\n" + body + "}\n";
  },
  /**
   * 姘镐箙寰幆锛氭棤鏉′欢姘镐箙鎵ц body锛坵hile(true)锛夈€?
   * 涓庛€屽綋xxx鍒欏惊鐜€嶆牴鏈笉鍚岋細鏈潡娌℃湁浠讳綍鏉′欢锛屾案杩滃惊鐜€?
   * 寰幆浣撳唴寤鸿鍚?绛夊緟"绉湪锛堢瓑寰匩鍒?绛夊緟N姣锛夎鍑篊PU锛岄伩鍏嶅崰婊′竴涓牳蹇冿紱缂虹渷涔熶細涓€鐩磋繍琛屼笉涓柇銆?
   * 琚噸杞?涓柇鏃惰嚜鍔ㄩ€€鍑恒€?
   */
  "cb_loop_forever": function (block) {
    var body = javaGenerator.statementToCode(block, "DO");
    return "while (true) {\n" + body + "}\n";
  },
  /**
   * do-while 寰幆锛氳嚦灏戞墽琛屼竴娆?body锛屾潯浠朵负鐪熸椂缁х画寰幆銆?
   * 鍚?while 娉ㄦ剰浜嬮」銆?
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
    // 鏈€浣?1 tick (50ms)
    return "ctx.sleepTicks(Math.max(1L, (long)((" + n + ") * 20L / 1000L)));\n";
  },
  "cb_break": function (block) { return "break;\n"; },
  "cb_continue": function (block) { return "continue;\n"; },

  // ----- 鏁板 -----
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

  // ----- 瀛楃涓?-----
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

  // ----- 绫诲瀷杞崲 -----
  "cb_cast": function (block) {
    var type = block.getFieldValue("TYPE");
    var v = javaGenerator.valueToCode(block, "VALUE", JAVA_ORDER.UNARY_PREFIX) || "0";
    if (type === "String") return ["String.valueOf(" + v + ")", JAVA_ORDER.MEMBER];
    return ["(" + type + ")(" + v + ")", JAVA_ORDER.UNARY_PREFIX];
  },

  // ----- 鐘舵€?/ 璁℃椂 -----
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

  // ----- 鑷畾涔夎繃绋?-----
  "cb_procedure_def": function (block) {
    var name = sanitizeIdent(block.getFieldValue("NAME")) || "myProc";
    var param = sanitizeIdent(block.getFieldValue("PARAM"));
    var body = javaGenerator.statementToCode(block, "BODY");
    // 杩囩▼瀹氫箟鐢ㄦ爣璁板寘浣忔柟娉曚綋锛宻ave() 鐨?extractProcedures 浼氭妸瀹冩娊鎴愮被绾ф柟娉?
    var marker = param ? (name + " " + param) : (name + " NONE");
    return "// PROC_DEF_START " + marker + "\n" + body + "\n// PROC_DEF_END\n";
  },
  "cb_procedure_call": function (block) {
    var name = sanitizeIdent(block.getFieldValue("NAME")) || "myProc";
    var arg = javaGenerator.valueToCode(block, "ARG", JAVA_ORDER.ATOMIC) || "0";
    return name + "((int)(" + arg + "));\n";
  },

  // 瀵煎叆搴?
  "cb_import_preset": function (block) { return ""; },
  "cb_import_custom": function (block) { return ""; },

  // ----- 鎺у埗鍙?/ 鑱婂ぉ妗?-----
  "cb_console_msg": function (block) {
    var text = javaGenerator.valueToCode(block, "TEXT", JAVA_ORDER.NONE) || '"(绌?"';
    return "ctx.sendMessage(" + text + ");\n";
  },
  "cb_console_click": function (block) {
    var text = javaGenerator.valueToCode(block, "TEXT", JAVA_ORDER.NONE) || '"閾炬帴"';
    var url = (block.getFieldValue("URL") || "").replace(/\\/g, "\\\\").replace(/"/g, '\\"').replace(/\n/g, " ");
    return "ctx.sendClickable(" + text + ", \"" + url + "\");\n";
  },
  "cb_console_sound": function (block) {
    var sound = (block.getFieldValue("SOUND") || "block.note_block.harp").replace(/\\/g, "\\\\").replace(/"/g, '\\"');
    return "ctx.playSound(\"" + sound + "\");\n";
  },
  "cb_console_actionbar": function (block) {
    var text = javaGenerator.valueToCode(block, "TEXT", JAVA_ORDER.NONE) || '"(绌?"';
    return "ctx.sendActionBar(" + text + ");\n";
  },
  "cb_console_title": function (block) {
    var text = javaGenerator.valueToCode(block, "TEXT", JAVA_ORDER.NONE) || '"(绌?"';
    return "ctx.sendTitle(" + text + ");\n";
  },

  // ----- 闊抽 -----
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

  // ----- 绗簩绐楀彛鐗规晥锛堝攪鑹插彔鍔?/ 閲嶇粯锛?----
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

  // ----- 鍙厤缃浜岀獥鍙ｏ紙澶氱獥鍙?+ 鑷畾涔夊ぇ灏?浣嶇疆/鍏ㄥ睆/鍙叧闂級-----
  "cb_create_configurable_window": function (block) {
    var id = javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""';
    var w = javaGenerator.valueToCode(block, "W", JAVA_ORDER.ATOMIC) || "400";
    var h = javaGenerator.valueToCode(block, "H", JAVA_ORDER.ATOMIC) || "300";
    var x = javaGenerator.valueToCode(block, "X", JAVA_ORDER.ATOMIC) || "100";
    var y = javaGenerator.valueToCode(block, "Y", JAVA_ORDER.ATOMIC) || "100";
    var closable = javaGenerator.valueToCode(block, "CLOSABLE", JAVA_ORDER.ATOMIC) || "true";
    var full = javaGenerator.valueToCode(block, "FULLSCREEN", JAVA_ORDER.ATOMIC) || "true";
    var res = javaGenerator.valueToCode(block, "RESIZABLE", JAVA_ORDER.ATOMIC) || "true";
    return "ctx.createSecondWindow(" + id + ", " + w + ", " + h + ", " + x + ", " + y + ", "
        + closable + ", " + full + ", " + res + ")";
  },
  "cb_resize_configurable_window": function (block) {
    var id = javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""';
    var w = javaGenerator.valueToCode(block, "W", JAVA_ORDER.ATOMIC) || "400";
    var h = javaGenerator.valueToCode(block, "H", JAVA_ORDER.ATOMIC) || "300";
    return "ctx.resizeSecondWindow(" + id + ", " + w + ", " + h + ");\n";
  },
  "cb_toggle_configurable_fullscreen": function (block) {
    var id = javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""';
    return "ctx.toggleSecondWindowFullscreen(" + id + ");\n";
  },
  "cb_set_configurable_window_color": function (block) {
    var id = javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""';
    var r = javaGenerator.valueToCode(block, "R", JAVA_ORDER.ATOMIC) || "0.0";
    var g = javaGenerator.valueToCode(block, "G", JAVA_ORDER.ATOMIC) || "0.0";
    var b = javaGenerator.valueToCode(block, "B", JAVA_ORDER.ATOMIC) || "0.0";
    var a = javaGenerator.valueToCode(block, "A", JAVA_ORDER.ATOMIC) || "1.0";
    return "ctx.setSecondWindowColor(" + id + ", " + r + ", " + g + ", " + b + ", " + a + ");\n";
  },
  "cb_close_configurable_window": function (block) {
    var id = javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""';
    return "ctx.closeSecondWindow(" + id + ");\n";
  },
  "cb_has_configurable_window": function (block) {
    var id = javaGenerator.valueToCode(block, "ID", JAVA_ORDER.ATOMIC) || '""';
    return "ctx.hasSecondWindow(" + id + ")";
  },

  // ----- 鍛戒护锛堝懡浠ゆ柟鍧楀紡锛?----
  "cb_command": function (block) {
    var cmd = javaGenerator.valueToCode(block, "CMD", JAVA_ORDER.NONE) || '""';
    return "ctx.executeCommand(" + cmd + ");\n";
  },

  // ----- 鍛戒护绉湪锛堝浘褰㈠寲 鈫?鍛戒护 鈫?executeCommand锛?----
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
  "cb_cmd_raw": function (b) {
    var c = b.getFieldValue("CMD");
    return 'ctx.executeCommand("' + c.replace(/"/g, '\\"') + '");\n';
  }
};

// ===== 浜岀淮鏁扮粍鍒濆鍖栫Н鏈細琛屾暟 脳 鍒楁暟 鐩存帴濉暟瀛楋紝鑷姩鐢熸垚鏂瑰舰缃戞牸锛堜笉鍐嶇敤榻胯疆鍔犺锛?====
// 琛屾暟鍜屽垪鏁伴兘鏄?field_input 鏁板瓧锛岄€昏緫瀹屽叏瀵圭О锛涙敼鍏朵腑浠绘剰涓€涓嵆閲嶆帓缃戞牸锛屾棤闇€鎵嬪姩鍔犺銆?
(function () {
  var proto = Blockly.Blocks['cb_array2d_init'];
  var origInit = proto.init;
  proto.init = function () {
    origInit.call(this);
    this.setInputsInline(true);
    this.rebuildShape_();
  };
  proto.rebuildShape_ = function () {
    // 1) 澶囦唤宸茶繛鎺ョ殑瀛愬潡锛屽姞/鍒犺鍒楁椂鍒妸濉ソ鐨勫€煎紕涓?
    var saved = {};
    for (var i = 0; i < this.inputList.length; i++) {
      var inp = this.inputList[i];
      if (inp.name && /^R\d+C\d+$/.test(inp.name)) {
        saved[inp.name] = inp.connection ? inp.connection.targetBlock() : null;
      }
    }
    // 2) 鍒犳帀鎵€鏈夋棫鏍煎瓙杈撳叆锛堝悕瀛楀舰濡?R0C1锛?
    var names = Object.keys(saved);
    for (var j = 0; j < names.length; j++) this.removeInput(names[j]);

    // 3) 鎸夈€岃鏁?脳 鍒楁暟銆嶉噸寤猴紱琛?鍒楅兘闄愬畾 1~8
    var rows = parseInt(this.getFieldValue('ROWS'), 10);
    if (isNaN(rows) || rows < 1) rows = 1;
    if (rows > 8) rows = 8;
    var cols = parseInt(this.getFieldValue('COLS'), 10);
    if (isNaN(cols) || cols < 1) cols = 1;
    if (cols > 8) cols = 8;
    this.setInputsInline(true);             // 鍚屼竴琛岀殑鏍煎瓙妯悜鎺掞紝鐪嬭捣鏉ュ儚"琛ㄦ牸"
    for (var r = 0; r < rows; r++) {
      for (var c = 0; c < cols; c++) {
        var name = 'R' + r + 'C' + c;
        var input = this.appendValueInput(name).setCheck('String');
        input.appendField(r === 0 && c === 0
            ? '绗?琛?
            : (c === 0 ? '绗? + (r + 1) + '琛? : ''));
        // 4) 鎶婂師鏉ョ殑鍐呭鎺ュ洖鍘伙紙鍧楁病琚攢姣佹墠鎺ワ紝閬垮厤涓㈠け锛?
        var old = saved[name];
        if (old && !old.disposed) {
          try { input.connection.connect(old.outputConnection); } catch (e) { /* 鎺ヤ笉鍥炲氨绠椾簡 */ }
        }
      }
    }
  };
  // 鏀广€岃鏁般€嶆垨銆屽垪鏁般€嶆椂鑷姩鍚屾缃戞牸锛堥檺瀹氭湰绉湪鐨?ROWS/COLS 瀛楁锛岄伩鍏嶉€掑綊锛?
  proto.onchange = function (e) {
    if (!this.rendered || this.isInFlyout) return;
    if (e.type !== 'change' || (e.name !== 'ROWS' && e.name !== 'COLS')) return;
    this.rebuildShape_();
  };
})();

// ===== 宸ュ叿绠?=====
var toolbox = {
  "kind": "categoryToolbox",
  "contents": [
    { "kind": "category", "name": "[I/O] 杈撳叆/杈撳嚭", "colour": 230, "contents": [
      { "kind": "block", "type": "cb_cin" },
      { "kind": "block", "type": "cb_cin_all" },
      { "kind": "block", "type": "cb_input_changed" },
      { "kind": "block", "type": "cb_value_changed" },
      { "kind": "block", "type": "cb_cout" },
      { "kind": "block", "type": "cb_cout_all" },
      { "kind": "block", "type": "cb_debug_inputs" }
    ]},
    { "kind": "category", "name": "[Exec] 鎵ц/鍒ゆ柇鍛戒护", "colour": 45, "contents": [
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
      { "kind": "block", "type": "cb_exec_if_array" },
      { "kind": "block", "type": "cb_exec_if_array_value" },
      { "kind": "block", "type": "cb_exec_unless_array" },
      { "kind": "block", "type": "cb_exec_for_each_array" },
      { "kind": "block", "type": "cb_array_contains" }
    ]},
    { "kind": "category", "name": "[Var] 鍙橀噺", "colour": 330, "contents": [
      { "kind": "block", "type": "cb_var_decl" },
      { "kind": "block", "type": "cb_assign" },
      { "kind": "block", "type": "cb_var_get" },
      { "kind": "block", "type": "cb_cast" }
    ]},
    { "kind": "category", "name": "[Str] 瀛楃涓?, "colour": 160, "contents": [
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
    { "kind": "category", "name": "[Logic] 閫昏緫/浣嶈繍绠?, "colour": 210, "contents": [
      { "kind": "block", "type": "cb_negate" },
      { "kind": "block", "type": "logic_compare" },
      { "kind": "block", "type": "logic_operation" },
      { "kind": "block", "type": "cb_bitwise" },
      { "kind": "block", "type": "cb_modulo" },
      { "kind": "block", "type": "controls_if" },
      { "kind": "block", "type": "cb_ternary" }
    ]},
    { "kind": "category", "name": "[Loop] 寰幆/鎺у埗娴?, "colour": 120, "contents": [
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
    { "kind": "category", "name": "[Math] 鏁板", "colour": 230, "contents": [
      { "kind": "block", "type": "math_number" },
      { "kind": "block", "type": "math_arithmetic" },
      { "kind": "block", "type": "cb_math1" },
      { "kind": "block", "type": "cb_math2" },
      { "kind": "block", "type": "cb_math3" },
      { "kind": "block", "type": "cb_random" },
      { "kind": "block", "type": "cb_random_int" }
    ]},
    { "kind": "category", "name": "[State] 鐘舵€?璁℃椂", "colour": 290, "contents": [
      { "kind": "block", "type": "cb_state_get" },
      { "kind": "block", "type": "cb_state_set" },
      { "kind": "block", "type": "cb_tick" },
      { "kind": "block", "type": "cb_seconds" }
    ]},
    { "kind": "category", "name": "[Array1] 瀛楃涓叉暟缁?, "colour": 330, "contents": [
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
    { "kind": "category", "name": "[Array2] 浜岀淮鏁扮粍(琛ㄦ牸)", "colour": 330, "contents": [
      { "kind": "block", "type": "cb_array2d_init" },
      { "kind": "block", "type": "cb_array2d_set" },
      { "kind": "block", "type": "cb_array2d_get" },
      { "kind": "block", "type": "cb_array2d_rows" },
      { "kind": "block", "type": "cb_array2d_cols" },
      { "kind": "block", "type": "cb_array2d_find" },
      { "kind": "block", "type": "cb_array2d_row_join" },
      { "kind": "block", "type": "cb_array2d_clear" }
    ]},
    { "kind": "category", "name": "[Player] 鐜╁", "colour": 20, "contents": [
      { "kind": "block", "type": "cb_who_used" },
      { "kind": "block", "type": "cb_who_used_nearby" },
      { "kind": "block", "type": "cb_nearest_player" },
      { "kind": "block", "type": "cb_nearest_player_r" },
      { "kind": "block", "type": "cb_player_count" }
    ]},
    { "kind": "category", "name": "[Func] 鑷畾涔夎繃绋?, "colour": 350, "contents": [
      { "kind": "block", "type": "cb_procedure_def" },
      { "kind": "block", "type": "cb_procedure_call" }
    ]},
    { "kind": "category", "name": "[Lib] 瀵煎叆搴?(~100涓?", "colour": 60, "contents": [
      { "kind": "block", "type": "cb_import_preset" },
      { "kind": "block", "type": "cb_import_custom" }
    ]},
    { "kind": "category", "name": "[Chat] 鎺у埗鍙?鑱婂ぉ", "colour": 45, "contents": [
      { "kind": "block", "type": "cb_console_msg" },
      { "kind": "block", "type": "cb_console_click" },
      { "kind": "block", "type": "cb_console_sound" },
      { "kind": "block", "type": "cb_console_actionbar" },
      { "kind": "block", "type": "cb_console_title" }
    ]},
    { "kind": "category", "name": "[CMD] 鍛戒护绉湪", "colour": 45, "contents": [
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
    { "kind": "category", "name": "[Audio] 闊抽", "colour": 260, "contents": [
      { "kind": "block", "type": "cb_audio_play" },
      { "kind": "block", "type": "cb_audio_stop_all" },
      { "kind": "block", "type": "cb_audio_stop_file" }
    ]}
  ]
};

// ===== 鍒濆鍖栧伐浣滃尯 =====
var ws = Blockly.inject("blockly", {
  toolbox: toolbox,
  grid: { spacing: 20, length: 3, colour: "#ccc", length: 3 },
  zoom: { controls: true, wheel: true, startScale: 0.9, maxScale: 2, minScale: 0.5 },
  scrollbars: true,
  move: { drag: true, wheel: false },
  trashcan: false
});

function currentId() {
  return new URLSearchParams(location.search).get("id") || "";
}

function setStatus(msg, err) {
  var s = document.getElementById("status");
  s.textContent = msg;
  s.className = err ? "err" : "";
}

function showConsole(text, err) {
  var c = document.getElementById("console");
  c.style.display = "flex";
  var pre = document.getElementById("consoleText");
  pre.textContent = text;
  pre.className = err ? "err" : "";
}

function seedDefault() {
  var cout = ws.newBlock("cb_cout");
  cout.setFieldValue("0", "CHANNEL");
  var cin = ws.newBlock("cb_cin");
  cin.setFieldValue("0", "CHANNEL");
  cout.getInput("VALUE").connection.connect(cin.outputConnection);
  // 鎶婄Н鏈ㄦ斁鍒板伐浣滃尯涓ぎ鍋忓乏锛岄伩鍏嶅拰宸ュ叿绠遍噸鍙?
  cout.moveBy(80, 40);
  cin.moveBy(80, 40);
  ws.addTopBlock(cout);
  cout.initSvg(); cout.render();
}

// 鍚堟硶 import
function sanitizeImport(s) {
  s = (s || "").trim();
  if (/^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)*(\.\*)?$/.test(s)) return s;
  return null;
}

// 鍚堟硶 Java 鏍囪瘑绗︼紙杩囩▼鍚?鍙傛暟鍚嶏級
function sanitizeIdent(s) {
  s = (s || "").trim().replace(/[^A-Za-z0-9_\u4e00-\u9fff]/g, "_");
  if (!s) return null;
  if (/^[0-9]/.test(s)) s = "_" + s;
  return s;
}

// 鎵弿鏀堕泦 import
function collectImports() {
  var libs = [];
  ws.getAllBlocks(false).forEach(function (b) {
    if (b.type === "cb_import_preset" || b.type === "cb_import_custom") {
      var lib = sanitizeImport(b.getFieldValue("LIB"));
      if (lib && libs.indexOf(lib) < 0) libs.push(lib);
    }
  });
  return libs;
}

// 鎵弿鏀堕泦鎵€鏈夊彉閲忓悕 鈫?澹版槑涓虹被瀛楁锛堣В鍐?if/while 鍐呭畾涔夊悗璺ㄤ綔鐢ㄥ煙鎵句笉鍒扮鍙风殑闂锛?
function collectVarNames() {
  var names = [];
  ws.getAllBlocks(false).forEach(function (b) {
    if (b.type === "cb_var_decl" || b.type === "cb_var_get" || b.type === "cb_assign") {
      var n = sanitizeIdent(b.getFieldValue("NAME"));
      if (n && names.indexOf(n) < 0) names.push(n);
    }
  });
  return names;
}

// 杞箟姝ｅ垯鐗规畩瀛楃
function escapeRegex(s) {
  return s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

// ===== 鍔犺浇鐜版湁绉湪 =====
function loadExisting() {
  var id = currentId();
  if (!id) return;
  fetch("/load?id=" + encodeURIComponent(id)).then(function (r) {
    if (!r.ok) return null;
    try { return r.json(); } catch (e) { return null; }
  }).then(function (j) {
    if (j && j.xml) {
      try {
        var dom = typeof Blockly.utils !== "undefined" && Blockly.utils.xml
          ? Blockly.utils.xml.textToDom(j.xml)
          : (new DOMParser()).parseFromString(j.xml, "text/xml");
        Blockly.Xml.domToWorkspace(dom, ws);
        setStatus("宸茶浇鍏ョ幇鏈夌▼搴?);
        return;
      } catch (e) {
        // 宸蹭繚瀛樼殑绉湪鏂囦欢鎹熷潖锛氭彁绀洪敊璇苟淇濈暀绌虹櫧宸ヤ綔鍖猴紝缁濅笉鍐嶈嚜鍔ㄥ绀轰緥鍧?
        setStatus("绉湪鏂囦欢鎹熷潖锛屽凡娓呯┖宸ヤ綔鍖猴細" + e.message, true);
        return;
      }
    }
    // 宸蹭繚瀛樿繃绋嬪簭锛坋xists=true锛変絾 xml 涓虹┖锛氬皧閲嶇敤鎴蜂富鍔ㄦ竻绌哄悗鐨勭┖宸ヤ綔鍖猴紝涓嶅绀轰緥
    if (j && j.exists) return;
    // 浠呫€屼粠鏈繚瀛樿繃銆嶇殑鍏ㄦ柊绋嬪簭鎵嶅涓や釜绀轰緥鍧?
    seedDefault();
  }).catch(function () {
    // 鍔犺浇璇锋眰澶辫触锛氫笉濉炵ず渚嬶紝淇濈暀绌虹櫧宸ヤ綔鍖?
  });
}

// ===== 鍔犺浇鍛戒护閰嶇疆 =====
function loadCmdConfig() {
  var id = currentId();
  if (!id) return;
  fetch("/cmdconfig?id=" + encodeURIComponent(id)).then(function (r) {
    if (!r.ok) return null;
    try { return r.json(); } catch (e) { return null; }
  }).then(function (j) {
    if (!j) return;
    document.getElementById("cmdInput").value = j.command || "";
    document.getElementById("cmdMode").value = String(j.mode || 0);
    document.getElementById("cmdAuto").checked = !!j.auto;
  }).catch(function () {});
}

// ===== 淇濆瓨鍛戒护閰嶇疆 =====
function saveCmdConfig() {
  var id = currentId();
  if (!id) return;
  var cmd = document.getElementById("cmdInput").value;
  var mode = document.getElementById("cmdMode").value;
  var auto = document.getElementById("cmdAuto").checked;
  fetch("/cmdconfig", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ id: id, command: cmd, mode: mode, auto: auto })
  }).then(function (r) {
    var msg = document.getElementById("cmdMsg");
    if (r.ok) { msg.textContent = "鉁撳懡浠ゅ凡淇濆瓨"; setTimeout(function(){ msg.textContent = ""; }, 3000); }
    else { msg.textContent = "鉁楀懡浠や繚瀛樺け璐?; }
  }).catch(function () {});
}

// ===== 鍥惧舰鍖?鈫?鍛戒护瀛楃涓?=====
function generateCommandFromBlocks() {
  var top = ws.getTopBlocks();
  var cmds = [];
  for (var i = 0; i < top.length; i++) {
    var b = top[i];
    while (b) {
      var cmd = blockToCommand(b);
      if (cmd) cmds.push(cmd);
      b = b.getNextBlock();
    }
  }
  var msg = document.getElementById("cmdMsg");
  if (cmds.length > 0) {
    document.getElementById("cmdInput").value = cmds.join("\n");
    msg.textContent = "鉁撳凡鐢熸垚 " + cmds.length + " 鏉″懡浠?;
    msg.style.color = "#6c6";
  } else {
    msg.textContent = "鉁楁病鏈夊懡浠ょН鏈?;
    msg.style.color = "#c66";
  }
  setTimeout(function () { msg.textContent = ""; }, 3000);
}

function blockToCommand(b) {
  if (!b) return null;
  switch (b.type) {
    case "cb_cmd_give":
      return "give " + b.getFieldValue("TARGET") + " " + b.getFieldValue("ITEM") + " " + b.getFieldValue("COUNT");
    case "cb_cmd_tp":
      return "tp " + b.getFieldValue("TARGET") + " " + b.getFieldValue("X") + " " + b.getFieldValue("Y") + " " + b.getFieldValue("Z");
    case "cb_cmd_say":
      return "say " + b.getFieldValue("MSG");
    case "cb_cmd_summon":
      return "summon " + b.getFieldValue("ENTITY") + " " + b.getFieldValue("X") + " " + b.getFieldValue("Y") + " " + b.getFieldValue("Z");
    case "cb_cmd_effect":
      return "effect give " + b.getFieldValue("TARGET") + " " + b.getFieldValue("EFFECT") + " " + b.getFieldValue("DURATION") + " " + b.getFieldValue("AMP");
    case "cb_cmd_setblock":
      return "setblock " + b.getFieldValue("X") + " " + b.getFieldValue("Y") + " " + b.getFieldValue("Z") + " " + b.getFieldValue("BLOCK");
    case "cb_cmd_fill":
      return "fill " + b.getFieldValue("X1") + " " + b.getFieldValue("Y1") + " " + b.getFieldValue("Z1") + " " + b.getFieldValue("X2") + " " + b.getFieldValue("Y2") + " " + b.getFieldValue("Z2") + " " + b.getFieldValue("BLOCK");
    case "cb_cmd_kill":
      return "kill " + b.getFieldValue("TARGET");
    case "cb_cmd_gamemode":
      return "gamemode " + b.getFieldValue("MODE") + " " + b.getFieldValue("TARGET");
    case "cb_cmd_time":
      return "time set " + b.getFieldValue("TIME");
    case "cb_cmd_weather":
      return "weather " + b.getFieldValue("WEATHER");
    case "cb_cmd_title":
      return "title " + b.getFieldValue("TARGET") + " title " + JSON.stringify(b.getFieldValue("MSG"));
    case "cb_cmd_raw":
      return b.getFieldValue("CMD");
    default:
      return null;
  }
}
function save() {
  var id = currentId();
  if (!id) { setStatus("缂哄皯鏂瑰潡 ID锛屾棤娉曚繚瀛?, true); return; }
  saveCmdConfig();
  var code = javaGenerator.workspaceToCode(ws);
  var imports = collectImports();
  var importLines = imports.map(function (l) { return "import " + l + ";"; }).join("\n");

  // 鏀堕泦鑷畾涔夎繃绋嬪畾涔夛紝鎻愬彇涓虹嫭绔嬫柟娉?
  var procedures = extractProcedures(code);

  // 鏀堕泦鎵€鏈夊彉閲忓悕 鈫?澹版槑涓虹被瀛楁锛堣В鍐?if/while 鍐呭畾涔夊悗璺ㄤ綔鐢ㄥ煙鎵句笉鍒扮鍙凤級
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
  setStatus("姝ｅ湪淇濆瓨鈥? + (imports.length ? "锛堝惈 " + imports.length + " 鏉?import锛? : ""));
  fetch("/save", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ id: id, ext: "java", code: code, xml: xml })
  }).then(function (r) {
    if (!r.ok) throw new Error("HTTP " + r.status);
    // 淇濆瓨鎴愬姛鍚庤嚜鍔ㄧ紪璇?
    setStatus("宸蹭繚瀛橈紝姝ｅ湪缂栬瘧鈥?);
    return fetch("/compile", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ id: id }) });
  }).then(function (r) {
    return r.json();
  }).then(function (j) {
    if (j.ok) {
      setStatus("鉁?宸蹭繚瀛樺苟缂栬瘧鎴愬姛锛丮C 宸茶嚜鍔ㄥ簲鐢?);
      showConsole(j.output, false);
    } else {
      setStatus("鉁?宸蹭繚瀛樹絾缂栬瘧澶辫触锛堣涓嬫柟鎺у埗鍙帮級", true);
      showConsole(j.output, true);
    }
    fetch("/close").catch(function () {});
  }).catch(function (e) {
    setStatus("淇濆瓨澶辫触锛? + e.message, true);
  });
}

// 浠庣敓鎴愮殑浠ｇ爜涓娊鍙栬嚜瀹氫箟杩囩▼瀹氫箟 鈫?绫荤骇鏂规硶锛涘叾浣欒鍙ョ暀鍦?onTick 浣撳唴
function extractProcedures(code) {
  var methods = "";
  var noParamProcs = []; // 鏃犲弬鏁拌繃绋嬪悕鍒楄〃锛岀敤浜庡悗澶勭悊璋冪敤
  var lines = code.split("\n");
  var out = [];
  var i = 0;
  while (i < lines.length) {
    // trim() 娑堥櫎宓屽鍧楀唴鐨勭缉杩涳紝浣?PROC_DEF_START 鏍囪鍦?if/while 鍐呬篃鑳借璇嗗埆
    // \w 鍦?JS 涓笉鍚腑鏂囷紱杩囩▼鍚?鍙傛暟鍚嶇粡 sanitizeIdent 鍙繚鐣欎腑鏂囷紙\u4e00-\u9fff锛?
    var trimmed = lines[i].trim();
    var m = trimmed.match(/^\/\/ PROC_DEF_START ([\w\u4e00-\u9fff]+)(?: ([\w\u4e00-\u9fff]+|NONE))?$/);
    if (m) {
      var name = m[1], param = m[2];
      i++;
      var bodyLines = [];
      while (i < lines.length && !lines[i].trim().match(/^\/\/ PROC_DEF_END$/)) {
        bodyLines.push(lines[i]);
        i++;
      }
      i++; // 璺宠繃 PROC_DEF_END
      if (param && param !== "NONE") {
        methods += "    void " + name + "(int " + param + ") {\n" + bodyLines.join("\n") + "\n    }\n";
      } else {
        methods += "    void " + name + "() {\n" + bodyLines.join("\n") + "\n    }\n";
        noParamProcs.push(name);
      }
      continue;
    }
    out.push(lines[i]);
    i++;
  }
  var calls = out.join("\n");
  // 鍚庡鐞嗭細鎶婃棤鍙傛暟杩囩▼鐨勮皟鐢?name((int)(xxx)); 鏀逛负 name();
  noParamProcs.forEach(function (name) {
    var re = new RegExp("(\\s*)" + escapeRegex(name) + "\\(\\(int\\).*?\\);", "g");
    calls = calls.replace(re, "$1" + name + "();");
  });
  return { methods: methods, calls: calls };
}

// ===== 缂栬瘧 =====
function compile() {
  var id = currentId();
  if (!id) { setStatus("缂哄皯鏂瑰潡 ID锛屾棤娉曠紪璇?, true); return; }
  setStatus("姝ｅ湪缂栬瘧鈥?);
  fetch("/compile?id=" + encodeURIComponent(id), { method: "POST" }).then(function (r) {
    if (!r.ok) throw new Error("HTTP " + r.status);
    try { return r.json(); } catch (e) { return { ok: false, output: "鍝嶅簲瑙ｆ瀽澶辫触" }; }
  }).then(function (j) {
    showConsole(j.output || (j.ok ? "缂栬瘧鎴愬姛 鉁? : "缂栬瘧澶辫触"), !j.ok);
    setStatus(j.ok ? "缂栬瘧鎴愬姛 鉁? : "缂栬瘧澶辫触锛岃涓嬫柟鎺у埗鍙?, !j.ok);
  }).catch(function (e) {
    showConsole("璇锋眰澶辫触锛? + e.message, true);
    setStatus("缂栬瘧璇锋眰澶辫触锛? + e.message, true);
  });
}

// ===== 缂栬緫婧愮爜鍔熻兘 =====
document.getElementById("source").onclick = function () {
  var id = currentId();
  if (!id) return;
  var code = javaGenerator.workspaceToCode(ws);
  var imports = collectImports();
  var importLines = imports.map(function (l) { return "import " + l + ";"; }).join("\n");
  var proc = extractProcedures(code);
  var varNames = collectVarNames();
  var varFields = varNames.map(function (n) { return "    private int " + n + ";"; }).join("\n");
  var fullCode = "import codeblockmod.api.CodeBlockProgram;\n" +
    "import codeblockmod.api.CodeContext;\n" +
    (importLines ? importLines + "\n" : "") +
    "public class CB_" + id + " implements CodeBlockProgram {\n" +
    "    private CodeContext ctx;\n" +
    "    private long tick;\n" +
    (varFields ? varFields + "\n" : "") +
    proc.methods +
    "    public void onTick(CodeContext ctx, long tick) {\n" +
    "        this.ctx = ctx;\n" +
    "        this.tick = tick;\n" +
    proc.calls +
    "    }\n}\n";
  document.getElementById("sourceText").value = fullCode;
  document.getElementById("sourceOverlay").style.display = "flex";
};

document.getElementById("sourceClose").onclick = function () {
  document.getElementById("sourceOverlay").style.display = "none";
};

document.getElementById("sourceSave").onclick = function () {
  var id = currentId();
  if (!id) { alert("缂哄皯鏂瑰潡 ID"); return; }
  var code = document.getElementById("sourceText").value;
  var xml = "";
  try { xml = Blockly.Xml.domToText(Blockly.Xml.workspaceToDom(ws)); } catch (e) { xml = ""; }
  setStatus("姝ｅ湪淇濆瓨婧愮爜鈥?);
  fetch("/save", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ id: id, ext: "java", code: code, xml: xml })
  }).then(function (r) {
    if (!r.ok) throw new Error("HTTP " + r.status);
    setStatus("婧愮爜宸蹭繚瀛?);
    document.getElementById("sourceOverlay").style.display = "none";
    fetch("/close").catch(function () {});
  }).catch(function (e) {
    setStatus("婧愮爜淇濆瓨澶辫触锛? + e.message, true);
  });
};

document.getElementById("save").onclick = save;
document.getElementById("compile").onclick = compile;
document.getElementById("clear").onclick = function () { ws.clear(); };
document.getElementById("cmdGenBtn").onclick = generateCommandFromBlocks;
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
document.getElementById("renameBtn").onclick = function () {
  var oldId = currentId();
  var newName = document.getElementById("renameInput").value.trim();
  var msg = document.getElementById("renameMsg");
  if (!newName) { msg.textContent = "鍚嶅瓧涓嶈兘涓虹┖"; return; }
  if (!/^[\w涓€-榫+$/.test(newName)) { msg.textContent = "鍙兘鐢ㄥ瓧姣?鏁板瓧/涓嬪垝绾?涓枃"; return; }
  fetch("/rename?id=" + encodeURIComponent(oldId) + "&name=" + encodeURIComponent(newName))
    .then(function () { window.location.href = "/editor.html?id=" + encodeURIComponent(newName); })
    .catch(function () { msg.textContent = "鏀瑰悕澶辫触"; });
};
document.getElementById("consoleClose").onclick = function () {
  document.getElementById("console").style.display = "none";
};

// 鍙?Shift+鍙抽敭杩涘叆鏀瑰悕妯″紡锛氭樉绀烘敼鍚嶆骞堕濉綋鍓嶅悕瀛?
(function () {
  if (new URLSearchParams(location.search).get("rename")) {
    document.getElementById("renameBox").style.display = "block";
    document.getElementById("renameInput").value = currentId();
  }
})();

loadExisting();
loadCmdConfig();
setStatus("灏辩华锛坕d=" + (currentId() || "?") + "锛?);

// 鏄剧ず IME 鎻愮ず锛?绉掑悗鑷姩娑堝け锛?
setTimeout(function () {
  var hint = document.getElementById("imeHint");
  hint.style.display = "block";
  setTimeout(function () { hint.style.display = "none"; }, 5000);
}, 2000);

