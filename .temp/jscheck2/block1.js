
  // 主题令牌要在首帧前落地，避免刷新时闪一下默认配色
  (function () {
    var t = "glass", mode = "";
    try {
      t = localStorage.getItem("cb-theme") || "glass";
      mode = localStorage.getItem("cb-mode") || "";
    } catch (e) {}
    if (["glass", "win10", "win7", "skeuo"].indexOf(t) < 0) t = "glass";
    if (mode !== "light" && mode !== "dark") mode = (t === "win10" || t === "win7") ? "light" : "dark";
    document.documentElement.setAttribute("data-theme", t);
    document.documentElement.setAttribute("data-mode", mode);
    var tw = 0;
    try { tw = parseFloat(localStorage.getItem("cb-toolbox-w")); } catch (e) {}
    if (tw > 0) {
      tw = Math.max(140, Math.min(340, tw));
      document.documentElement.style.setProperty("--toolbox-w", tw + "px");
    }
  })();
