
console.log("[CodeBlock Editor v2.6] 多语言系统（zh/en/ru/ko/ar/fr）+图片/视频显示源");
// ⚠️ V3.41c 页面级报错可见化：任何 JS 异常直接打到状态栏（红字），不用 F12 也能看到崩点。
// 背景：按钮全部报销/积木叠 0 这类问题都是初始化链上某句拖异常，后续绑定全跳过；
// 用户难开 F12，把错误展示到 #status 最近直接。
window.onerror = function (msg, src, line, col) {
  var detail = "JS错误: " + msg + " @行" + line + ":" + col + (src && src.indexOf("editor") < 0 && src.length < 40 ? " (" + src + ")" : "");
  try {
    var s = document.getElementById("status");
    if (s) {
      var m = s.querySelector(".msg");
      if (m) m.textContent = detail; else s.textContent = detail;
      s.className = "err";
    }
  } catch (e2) {}
  try { if (typeof showConsole === "function") showConsole(detail, true); } catch (e3) {}
  return false; // 不拦截控制台原始输出
};
// ===== V3.41 多语言框架 =====
// 机制：I18N.t(key) 查词典；缺失回落 zh；?lang=xx 初始 + localStorage 记忆 + 顶栏下拉切换。
// 积木 label/tooltip/msg0 用英文键（Blockly 标准做法），词典负责全部界面语言。
// RTL（阿拉伯语）：html[dir] 切换，Blockly 原生支持 RTL 渲染。
var I18N = (function () {
  var LANGS = [
    ["zh", "中文"], ["en", "English"], ["ru", "Русский"],
    ["ko", "한국어"], ["ar", "العربية"], ["fr", "Français"]
  ];
  var dicts = {
    zh: {
      "ui.save": "保存并应用", "ui.compile": "编译", "ui.source": "编辑源码", "ui.clear": "清空",
      "ui.openBrowser": "🌐 在浏览器打开", "ui.openJava": "📄 用默认应用打开 Java 代码",
      "ui.openFolder": "📂 打开代码文件夹", "ui.detectScreen": "🔍 检测全部界面", "ui.regionSelect": "🔲 框选区域",
      "ui.windowProbe": "🪟 检测窗口信息",
      "wi.hint.waiting": "2 秒后编辑器将最小化：请点击目标窗口（任意应用， 60 秒内）…",
      "wi.hint.captured": "窗口信息已采集，编辑器已恢复", "wi.hint.timeout": "未检测到焦点切换（60 秒超时）",
      "wi.hint.fail": "窗口信息采集请求失败（MC 未运行或系统不支持）: ",
      "ui.consoleTitle": "控制台", "ui.close": "关闭", "ui.status.ready": "就绪",
      "ui.exportJson": "导出 JSON", "ui.importJson": "导入 JSON", "ui.jsonHelp": "JSON 字段说明",
      "sel.none": "请先选择一个方块",
      "msg.icons.empty.1": "没有找到图标。", "msg.icons.empty.2": "把 png/jpg 图片放进存档目录的", "msg.icons.empty.3": "文件夹后再点右键菜单刷新选择。",
      "msg.iconPicker.title": "选择图标（存档 res/icons/ 目录）", "msg.iconPicker.loading": "加载中…", "msg.iconPicker.fail": "图标列表加载失败：",
      "menu.pickIcon": "📁 从文件选择图标（res/icons/）", "menu.clearIcon": "🧹 清空图标（用默认 LOGO）",
      "rs.hint.start": "请求框选…（请切换到游戏窗口操作）", "rs.hint.selecting": "框选中…（在 MC 里拖动选区）",
      "rs.hint.done": "框选完成并已回填: ", "rs.hint.canceled": "框选已取消", "rs.hint.notstarted": "框选未开始（MC 可能不在运行）",
      "rs.hint.fail": "框选请求失败（MC 未启动或编辑器不在本机）: ",
      "detect.fail": "检测请求失败（MC 未运行或 LocalServer 不可达）: ",
      "rs.done.line1": "框选完成：X=", "rs.done.rot": " 旋转=", "rs.done.mirror": " 镜像=",
      "rs.done.mirror.l": "左右", "rs.done.mirror.v": "上下", "rs.done.mirror.none": "无",
      "rs.done.warp": "\n扭曲 8 控制点: ", "rs.done.lasso": "\n套索点: ",
      "rs.done.line2": "\n参数已回填到「复刻屏幕区域」相关积木（选中优先，否则第一个，没有则自动新建）。",
      "block.regionmirror.tooltip": "复刻主窗口画面中框选的矩形区域到该小窗口（X/Y/宽/高=屏幕像素坐标，左上角为原点，与截图工具一致）。区域裁剪在绘制时完成——循环里逐帧改 X/Y 可做跟踪镜头效果，零额外抓帧成本。N=每多少帧抓一次（1=最流畅，10=默认）。配合『区域效果』积木可旋转/镜像。",
      "block.picture.tooltip": "在小窗口显示自定义图片。图片放存档 res/pictures/ 目录（填文件名如 logo.png），也可填绝对路径。窗口尺寸自动跟随图片分辨率；找不到图片时窗口置空并打日志。",
      "block.video.tooltip": "在小窗口播放自定义视频（mp4/H.264，无声音）。视频放存档 res/videos/ 目录（填文件名如 intro.mp4），也可填绝对路径。窗口尺寸自动跟随视频分辨率；开=循环播放，关=播完定格最后一帧。",
      "blk.detect": "检测全部界面", "blk.picture": "显示图片 编号%1 文件%2", "blk.video": "播放视频 编号%1 文件%2 循环%3",
      "taskbar.group": "任务栏分组",
      "ui.title": "代码方块编辑器",
      "cat.io": "[I/O] 输入/输出", "cat.exec": "[Exec] 执行/判断命令", "cat.var": "[Var] 变量",
      "cat.str": "[Str] 字符串", "cat.logic": "[Logic] 逻辑/位运算", "cat.loop": "[Loop] 循环/控制流",
      "cat.math": "[Math] 数学", "cat.state": "[State] 状态/计时", "cat.arr1": "[Array1] 字符串数组",
      "cat.arr2": "[Array2] 二维数组(表格)", "cat.player": "[Player] 玩家", "cat.func": "[Func] 自定义过程",
      "cat.lib": "[Lib] 导入库 (~100个)", "cat.chat": "[Chat] 控制台/聊天", "cat.cmd": "[CMD] 命令积木",
      "cat.audio": "[Audio] 音频", "cat.win": "[Win] 小窗口配置",
      "msg.loaded": "已载入现有程序", "msg.loadfail": "积木文件损坏，已清空工作区：",
      "msg.noid.save": "缺少方块 ID，无法保存", "msg.noid.compile": "缺少方块 ID，无法编译",
      "msg.saving": "正在保存…", "msg.saving.imports": "（含 ", "msg.saving.imports2": " 条 import）",
      "msg.saved.compile": "已保存，正在编译…", "msg.ok": "✓ 已保存并编译成功！",
      "msg.compilefail": "✗ 已保存但编译失败（见下方控制台）", "msg.savefail": "保存失败：",
      "msg.compiling": "正在编译…", "msg.compile.reqfail": "编译请求失败：",
      "msg.src.saving": "正在保存源码…", "msg.src.saved": "源码已保存", "msg.src.fail": "源码保存失败：",
      "msg.ready": "就绪（id=", "msg.ready.end": "）", "msg.color.ok": "已选颜色 #",
      "msg.rename.label": "改名（代码文件将变为 CB_<名字>.java）：", "msg.rename.btn": "改名",
      "msg.rename.empty": "名字不能为空", "msg.rename.bad": "只能用字母/数字/下划线/中文", "msg.rename.fail": "改名失败",
      "ctx.undo": "撤销", "ctx.redo": "重做", "ctx.clean": "整理积木", "ctx.colb": "折叠此积木", "ctx.expb": "展开此积木",
      "ctx.cola": "全部折叠", "ctx.expa": "全部展开", "ctx.delb": "删除积木", "ctx.delx": "删除 %1 个积木",
      "ctx.dup": "复制积木", "ctx.help": "帮助", "ctx.en": "启用积木", "ctx.dis": "禁用积木",
      "ctx.addc": "添加注释", "ctx.remc": "删除注释", "ctx.inline": "行内输入", "ctx.external": "外部输入",
      "ctx2.copy": "复制", "ctx2.cut": "剪切", "ctx2.paste": "粘贴", "ctx2.selectAll": "全选",
      "ctx2.copyLink": "复制链接地址", "ctx2.blockCopy": "复制选中积木", "ctx2.blockDelete": "删除选中积木",
      "ctx2.blockClean": "整理积木", "ctx2.refresh": "刷新页面", "ctx2.clearConsole": "清除控制台",
      "mode.block": "代码方块", "mode.cmd": "命令", "mode.blockTitle": "代码方块编辑器", "mode.cmdTitle": "命令编辑器",
      "cat.ez": "EZ 命令积木",
      "cat.ez_entity": "[EZ] 实体", "cat.ez_event": "[EZ] 事件", "cat.ez_server": "[EZ] 服务器",
      "cat.ez_type": "[EZ] 类型", "cat.ez_world": "[EZ] 世界",
      "json.help.title": "JSON 字段说明",
      "json.help.body": "format: codeblock.program（固定标识）\nversion: 1（格式版本，当前只支持 1）\nmeta.name: 方块 ID\nmeta.editor: block 或 cmd\nmeta.savedAt: 导出时间\nconfig.ext: java\nworkspace: 代码方块面板（含变量与过程）\ncommandWorkspace: 命令面板\n\nworkspace.blocks.blocks[]: 顶层积木数组。每项含 type（类型）、x/y（坐标）、fields（字段值）、inputs（子积木）、next（下一个积木）。\nworkspace.variables[]: 变量列表。\n\n改数值时只需改 fields 里的值；导入会先整份校验，任何一处不合法都会拒绝并保留当前内容。",
      "json.no.id": "缺少方块 ID，无法导出", "json.export.ok": "已导出 JSON 文件",
      "json.export.fail": "导出失败：", "json.pos": "（第 %1 行第 %2 列）",
      "json.tip.export": "把当前程序（含命令面板）导出为 JSON 文件",
      "json.tip.import": "从 JSON 文件导入程序（校验失败不会改动当前程序）",
      "json.tip.help": "查看 JSON 各字段的含义",
      "json.import.ok": "导入完成", "json.import.fail": "导入失败：",
      "json.parse.fail": "JSON 解析失败", "json.validate.fail": "校验未通过：",
      "json.dry.fail": "积木结构校验失败：", "msg.cmdloadfail": "命令面板加载失败："
    },
    en: {
      "ui.save": "Save & Apply", "ui.compile": "Compile", "ui.source": "Edit Source", "ui.clear": "Clear",
      "ui.openBrowser": "🌐 Open in Browser", "ui.openJava": "📄 Open Java in Default App",
      "ui.openFolder": "📂 Open Code Folder", "ui.detectScreen": "🔍 Detect All Screens", "ui.regionSelect": "🔲 Select Region",
      "ui.windowProbe": "🪟 Detect Window Info",
      "wi.hint.waiting": "Editor minimizes in 2s: click the target window (any app, within 60s)…",
      "wi.hint.captured": "Window info captured, editor restored", "wi.hint.timeout": "No focus change detected (60s timeout)",
      "wi.hint.fail": "Window info request failed (MC not running or OS unsupported): ",
      "ui.consoleTitle": "Console", "ui.close": "Close", "ui.status.ready": "Ready",
      "ui.exportJson": "Export JSON", "ui.importJson": "Import JSON", "ui.jsonHelp": "JSON field reference",
      "sel.none": "Select a code block first",
      "msg.icons.empty.1": "No icons found.", "msg.icons.empty.2": "Put png/jpg images into", "msg.icons.empty.3": "folder of the world save, then reopen the right-click menu.",
      "msg.iconPicker.title": "Pick icon (res/icons/)", "msg.iconPicker.loading": "Loading…", "msg.iconPicker.fail": "Icon list failed: ",
      "menu.pickIcon": "📁 Pick icon from file (res/icons/)", "menu.clearIcon": "🧹 Clear icon (use default LOGO)",
      "rs.hint.start": "Requesting selection… (switch to the game window)", "rs.hint.selecting": "Selecting… (drag in MC)",
      "rs.hint.done": "Region done & filled: ", "rs.hint.canceled": "Region selection canceled", "rs.hint.notstarted": "Selection not started (MC may be off)",
      "rs.hint.fail": "Selection request failed (MC off or editor not local): ",
      "detect.fail": "Detect request failed (MC not running or LocalServer unreachable): ",
      "rs.done.line1": "Region done: X=", "rs.done.rot": " rot=", "rs.done.mirror": " mirror=",
      "rs.done.mirror.l": "horizontal", "rs.done.mirror.v": "vertical", "rs.done.mirror.none": "none",
      "rs.done.warp": "\nWarp 8 points: ", "rs.done.lasso": "\nLasso points: ",
      "rs.done.line2": "\nParams filled into region blocks (selected first, else first found, auto-create if none).",
      "block.regionmirror.tooltip": "Mirror a rectangular region of the main window to this mini window (X/Y/W/H in screen pixels, top-left origin, like a screenshot tool). Cropping happens at draw time — change X/Y in a loop for a tracking-camera effect, zero extra capture cost. N=capture every N frames (1=smoothest, 10=default). Combine with the region-effect block for rotate/mirror.",
      "block.picture.tooltip": "Show a custom picture in this mini window. Put pictures in res/pictures/ of the world save (filename like logo.png), or use an absolute path. Window resizes to the picture automatically; missing file = blank window + log.",
      "block.video.tooltip": "Play a custom video in this mini window (mp4/H.264, silent). Put videos in res/videos/ of the world save (filename like intro.mp4), or use an absolute path. Window resizes to the video automatically; ON=loop, OFF=freeze on last frame.",
      "blk.detect": "Detect all screens", "blk.picture": "show picture id%1 file%2", "blk.video": "play video id%1 file%2 loop%3",
      "taskbar.group": "Taskbar group",
      "ui.title": "Code Block Editor",
      "cat.io": "[I/O] Inputs & Outputs", "cat.exec": "[Exec] Commands & Checks", "cat.var": "[Var] Variables",
      "cat.str": "[Str] Strings", "cat.logic": "[Logic] Logic & Bitwise", "cat.loop": "[Loop] Loops & Flow",
      "cat.math": "[Math] Math", "cat.state": "[State] State & Timer", "cat.arr1": "[Array1] Arrays",
      "cat.arr2": "[Array2] 2D Arrays (tables)", "cat.player": "[Player] Player", "cat.func": "[Func] Procedures",
      "cat.lib": "[Lib] Imports (~100)", "cat.chat": "[Chat] Console & Chat", "cat.cmd": "[CMD] Command Blocks",
      "cat.audio": "[Audio] Audio", "cat.win": "[Win] Mini Windows",
      "msg.loaded": "Existing program loaded", "msg.loadfail": "Corrupted block file, workspace cleared: ",
      "msg.noid.save": "Missing block ID, cannot save", "msg.noid.compile": "Missing block ID, cannot compile",
      "msg.saving": "Saving…", "msg.saving.imports": " (", "msg.saving.imports2": " imports)",
      "msg.saved.compile": "Saved, compiling…", "msg.ok": "✓ Saved & compiled OK!",
      "msg.compilefail": "✗ Saved but compile failed (see console)", "msg.savefail": "Save failed: ",
      "msg.compiling": "Compiling…", "msg.compile.reqfail": "Compile request failed: ",
      "msg.src.saving": "Saving source…", "msg.src.saved": "Source saved", "msg.src.fail": "Source save failed: ",
      "msg.ready": "Ready (id=", "msg.ready.end": ")", "msg.color.ok": "Picked color #",
      "msg.rename.label": "Rename (file becomes CB_<name>.java): ", "msg.rename.btn": "Rename",
      "msg.srcmode.on": "Source mode (hand-written code). 'Save & Apply' will overwrite it with generated code",
      "msg.srcmode.confirm": "This block has hand-written source (no block cache). 'Save & Apply' will overwrite it with generated code. Continue?",
      "msg.rename.empty": "Name cannot be empty", "msg.rename.bad": "Letters/digits/underscore/CJK only", "msg.rename.fail": "Rename failed",
      "ctx.undo": "Undo", "ctx.redo": "Redo", "ctx.clean": "Clean up blocks", "ctx.colb": "Collapse block", "ctx.expb": "Expand block",
      "ctx.cola": "Collapse all", "ctx.expa": "Expand all", "ctx.delb": "Delete block", "ctx.delx": "Delete %1 blocks",
      "ctx.dup": "Duplicate", "ctx.help": "Help", "ctx.en": "Enable block", "ctx.dis": "Disable block",
      "ctx.addc": "Add comment", "ctx.remc": "Remove comment", "ctx.inline": "Inline inputs", "ctx.external": "External inputs",
      "ctx2.copy": "Copy", "ctx2.cut": "Cut", "ctx2.paste": "Paste", "ctx2.selectAll": "Select all",
      "ctx2.copyLink": "Copy link address", "ctx2.blockCopy": "Duplicate selected block", "ctx2.blockDelete": "Delete selected block",
      "ctx2.blockClean": "Clean up blocks", "ctx2.refresh": "Reload page", "ctx2.clearConsole": "Clear console",
      "mode.block": "Code blocks", "mode.cmd": "Commands", "mode.blockTitle": "Code Block Editor", "mode.cmdTitle": "Command Editor",
      "cat.ez": "EZ command blocks",
      "cat.ez_entity": "[EZ] Entity", "cat.ez_event": "[EZ] Event", "cat.ez_server": "[EZ] Server",
      "cat.ez_type": "[EZ] Type", "cat.ez_world": "[EZ] World",
      "json.help.title": "JSON field reference",
      "json.help.body": "format: codeblock.program (fixed identifier)\nversion: 1 (format version, only 1 is supported)\nmeta.name: block id\nmeta.editor: block or cmd\nmeta.savedAt: export time\nconfig.ext: java\nworkspace: code-block panel (variables and procedures)\ncommandWorkspace: command panel\n\nworkspace.blocks.blocks[]: top-level blocks. Each has type, x/y, fields, inputs and next.\nworkspace.variables[]: variable list.\n\nEdit only values inside fields. Import validates the whole file first and keeps the current program if anything is invalid.",
      "json.no.id": "Missing block id, cannot export", "json.export.ok": "JSON file exported",
      "json.export.fail": "Export failed: ", "json.pos": " (line %1, col %2)",
      "json.tip.export": "Export the current program (both panels) as a JSON file",
      "json.tip.import": "Import a program from a JSON file (invalid files leave the current program untouched)",
      "json.tip.help": "Show the meaning of each JSON field",
      "json.import.ok": "Import complete", "json.import.fail": "Import failed: ",
      "json.parse.fail": "JSON parse failed", "json.validate.fail": "Validation failed: ",
      "json.dry.fail": "Block structure validation failed: ", "msg.cmdloadfail": "Command panel load failed: "
    }
  };
  // ru/ko/ar/fr：词条与 en 同键，译文分批补齐（未翻译键回落 en→zh）——避免一次性人工翻译巨额 tooltip（含数百积木）失真
  dicts.ru = {}; dicts.ko = {}; dicts.ar = {}; dicts.fr = {};
  var ru = { "ui.save": "Сохранить", "ui.compile": "Компилировать", "ui.source": "Исходник", "ui.clear": "Очистить",
    "ui.detectScreen": "🔍 Обнаружить все экраны", "ui.regionSelect": "🔲 Выделить область",
    "ui.windowProbe": "🪟 Информация об окне",
    "ui.consoleTitle": "Консоль", "ui.close": "Закрыть", "ui.status.ready": "Готово", "ui.title": "Редактор кода",
    "cat.io": "[I/O] Вход/Выход", "cat.exec": "[Exec] Команды/Проверки", "cat.var": "[Var] Переменные",
    "cat.str": "[Str] Строки", "cat.logic": "[Logic] Логика/Биты", "cat.loop": "[Loop] Циклы",
    "cat.math": "[Math] Математика", "cat.state": "[State] Состояние/Таймер", "cat.arr1": "[Array1] Массивы",
    "cat.arr2": "[Array2] 2D массивы", "cat.player": "[Player] Игрок", "cat.func": "[Func] Процедуры",
    "cat.lib": "[Lib] Импорт (~100)", "cat.chat": "[Chat] Консоль/Чат", "cat.cmd": "[CMD] Команды",
    "cat.audio": "[Audio] Аудио", "cat.win": "[Win] Мини-окна",
    "cat.ez_entity": "[EZ] Сущность", "cat.ez_event": "[EZ] Событие", "cat.ez_server": "[EZ] Сервер",
    "cat.ez_type": "[EZ] Тип", "cat.ez_world": "[EZ] Мир",
    "msg.ok": "✓ Сохранено и скомпилировано!", "msg.compiling": "Компиляция…", "msg.saving": "Сохранение…",
    "msg.rename.btn": "Переименовать",
    "blk.picture": "показать картинку id%1 файл%2", "blk.video": "воспроизвести видео id%1 файл%2 цикл%3" };
  var ko = { "ui.save": "저장 후 적용", "ui.compile": "컴파일", "ui.source": "소스 편집", "ui.clear": "비우기",
    "ui.detectScreen": "🔍 모든 화면 감지", "ui.regionSelect": "🔲 영역 선택",
    "ui.windowProbe": "🪟 창 정보 감지",
    "ui.consoleTitle": "콘솔", "ui.close": "닫기", "ui.status.ready": "준비", "ui.title": "코드 블록 편집기",
    "cat.io": "[I/O] 입출력", "cat.exec": "[Exec] 명령/판단", "cat.var": "[Var] 변수",
    "cat.str": "[Str] 문자열", "cat.logic": "[Logic] 논리/비트", "cat.loop": "[Loop] 반복",
    "cat.math": "[Math] 수학", "cat.state": "[State] 상태/타이머", "cat.arr1": "[Array1] 배열",
    "cat.arr2": "[Array2] 2차원 배열", "cat.player": "[Player] 플레이어", "cat.func": "[Func] 절차",
    "cat.lib": "[Lib] 임포트 (~100)", "cat.chat": "[Chat] 콘솔/채팅", "cat.cmd": "[CMD] 명령 블록",
    "cat.audio": "[Audio] 오디오", "cat.win": "[Win] 미니 창",
    "cat.ez_entity": "[EZ] 엔티티", "cat.ez_event": "[EZ] 이벤트", "cat.ez_server": "[EZ] 서버",
    "cat.ez_type": "[EZ] 유형", "cat.ez_world": "[EZ] 세계",
    "msg.ok": "✓ 저장 및 컴파일 성공!", "msg.compiling": "컴파일 중…", "msg.saving": "저장 중…",
    "msg.rename.btn": "이름 변경",
    "blk.picture": "그림 표시 id%1 파일%2", "blk.video": "영상 재생 id%1 파일%2 반복%3" };
  var ar = { "ui.save": "حفظ وتطبيق", "ui.compile": "ترجمة", "ui.source": "تحرير المصدر", "ui.clear": "تفريغ",
    "ui.detectScreen": "🔍 كشف كل الواجهات", "ui.regionSelect": "🔲 تحديد منطقة",
    "ui.windowProbe": "🪟 معلومات النافذة",
    "ui.consoleTitle": "وحدة التحكم", "ui.close": "إغلاق", "ui.status.ready": "جاهز", "ui.title": "محرر كتلة الشيفرة",
    "cat.io": "[I/O] إدخال/إخراج", "cat.exec": "[Exec] أوامر/تحقق", "cat.var": "[Var] متغيرات",
    "cat.str": "[Str] نصوص", "cat.logic": "[Logic] منطق/بت", "cat.loop": "[Loop] حلقات",
    "cat.math": "[Math] رياضيات", "cat.state": "[State] حالة/مؤقت", "cat.arr1": "[Array1] مصفوفات",
    "cat.arr2": "[Array2] مصفوفات 2D", "cat.player": "[Player] اللاعب", "cat.func": "[Func] إجراءات",
    "cat.lib": "[Lib] استيراد (~100)", "cat.chat": "[Chat] تحكم/دردشة", "cat.cmd": "[CMD] كتل أوامر",
    "cat.audio": "[Audio] صوت", "cat.win": "[Win] نوافذ صغيرة",
    "cat.ez_entity": "[EZ] كيان", "cat.ez_event": "[EZ] حدث", "cat.ez_server": "[EZ] خادم",
    "cat.ez_type": "[EZ] نوع", "cat.ez_world": "[EZ] عالم",
    "msg.ok": "✓ تم الحفظ والترجمة!", "msg.compiling": "جارٍ الترجمة…", "msg.saving": "جارٍ الحفظ…",
    "msg.rename.btn": "إعادة تسمية",
    "blk.picture": "إظهار صورة id%1 ملف%2", "blk.video": "تشغيل فيديو id%1 ملف%2 تكرار%3" };
  var fr = { "ui.save": "Enregistrer", "ui.compile": "Compiler", "ui.source": "Modifier la source", "ui.clear": "Vider",
    "ui.detectScreen": "🔍 Détecter tous les écrans", "ui.regionSelect": "🔲 Sélectionner une zone",
    "ui.windowProbe": "🪟 Infos de fenêtre",
    "ui.consoleTitle": "Console", "ui.close": "Fermer", "ui.status.ready": "Prêt", "ui.title": "Éditeur de blocs de code",
    "cat.io": "[I/O] Entrées/Sorties", "cat.exec": "[Exec] Commandes/Tests", "cat.var": "[Var] Variables",
    "cat.str": "[Str] Chaînes", "cat.logic": "[Logic] Logique/Bits", "cat.loop": "[Loop] Boucles",
    "cat.math": "[Math] Maths", "cat.state": "[State] État/Minuteur", "cat.arr1": "[Array1] Tableaux",
    "cat.arr2": "[Array2] Tableaux 2D", "cat.player": "[Player] Joueur", "cat.func": "[Func] Procédures",
    "cat.lib": "[Lib] Imports (~100)", "cat.chat": "[Chat] Console/Chat", "cat.cmd": "[CMD] Blocs de commande",
    "cat.audio": "[Audio] Audio", "cat.win": "[Win] Mini-fenêtres",
    "cat.ez_entity": "[EZ] Entité", "cat.ez_event": "[EZ] Événement", "cat.ez_server": "[EZ] Serveur",
    "cat.ez_type": "[EZ] Type", "cat.ez_world": "[EZ] Monde",
    "msg.ok": "✓ Enregistré et compilé !", "msg.compiling": "Compilation…", "msg.saving": "Enregistrement…",
    "msg.rename.btn": "Renommer",
    "blk.picture": "afficher image id%1 fichier%2", "blk.video": "lire vidéo id%1 fichier%2 boucle%3" };
  for (var k in ru) dicts.ru[k] = ru[k];
  for (var k2 in ko) dicts.ko[k2] = ko[k2];
  for (var k3 in ar) dicts.ar[k3] = ar[k3];
  for (var k4 in fr) dicts.fr[k4] = fr[k4];

  var current = "zh";
  function detect() {
    var url = new URLSearchParams(location.search).get("lang");
    var saved = null;
    try { saved = localStorage.getItem("cb-lang"); } catch (e) {}
    var cand = url || saved || "zh";
    return dicts[cand] ? cand : "zh";
  }
  function t(key) {
    var d = dicts[current] || {};
    if (d[key] !== undefined && d[key] !== "") return d[key];
    var e = dicts.en[key];       // 英文二级回落
    if (e !== undefined && e !== "") return e;
    return dicts.zh[key] !== undefined ? dicts.zh[key] : key; // 中文三级回落，最后返回键名
  }
  function set(lang) {
    current = dicts[lang] ? lang : "zh";
    try { localStorage.setItem("cb-lang", current); } catch (e) {}
    document.documentElement.lang = current;
    document.documentElement.dir = (current === "ar") ? "rtl" : "ltr";
    document.documentElement.style.fontFamily = (current === "ar") ? "Tahoma,'Segoe UI',sans-serif" : "";
  }
  set(detect());
  return { t: t, set: set, get: function () { return current; }, langs: LANGS,
    applyStatic: function () {
      // 静态 UI 文案绑定
      var map = { "save": "ui.save", "compile": "ui.compile", "source": "ui.source", "clear": "ui.clear",
        "openBrowser": "ui.openBrowser", "openJava": "ui.openJava", "openFolder": "ui.openFolder",
        "detectScreen": "ui.detectScreen", "regionSelect": "ui.regionSelect", "windowProbe": "ui.windowProbe", "consoleClose": "ui.close",
        "editorTitle": "ui.title", "renameLabel": "msg.rename.label", "renameBtn": "msg.rename.btn",
        "exportJson": "ui.exportJson", "importJson": "ui.importJson", "jsonHelp": "ui.jsonHelp" };
      for (var id in map) {
        var el = document.getElementById(id);
        if (!el) continue;
        // 按钮里带 SVG 图标：只改文字节点，别把图标一起冲掉
        var lbl = el.querySelector ? el.querySelector(".label") : null;
        if (lbl) lbl.textContent = stripIcon(t(map[id]));
        else el.textContent = t(map[id]);
      }
      var ct = document.querySelector("#console .head .title") || document.querySelector("#console .head span");
      if (ct) ct.textContent = t("ui.consoleTitle");
      var ih = document.querySelector("#iconPicker .head span:first-child");
      if (ih) ih.textContent = t("msg.iconPicker.title");
    } };
  // 旧版把所有调用写成了裸 t(...)，这里补一个全局别名（此前只暴露了 I18N.t）
  function stripIcon(s) {
    return String(s == null ? "" : s).replace(/^[\u{1F000}-\u{1FAFF}\u{2190}-\u{21FF}\u{2600}-\u{27BF}\u{2B00}-\u{2BFF}\u{FE0F}\u{200D}\s]+/u, "");
  }
})();
// 全文调用点都是裸 t(...)，这里导出全局别名（此前只暴露了 I18N.t）
var t = I18N.t;
