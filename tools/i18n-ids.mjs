/**
 * Turns the plaintext phrase lookups into stable ids: rewrites every t("<Chinese>") in the sources to
 * t("<id>") and writes the id tables for both shipped languages from one list, so code and tables cannot
 * drift apart.
 *
 * Usage: node tools/i18n-ids.mjs
 */
import { readdirSync, readFileSync, statSync, writeFileSync, mkdirSync } from "node:fs";
import path from "node:path";

// [id, Chinese, English]
const PHRASES = [
  ["item-name", "Polaroid", "Polaroid"],
  ["item-lore-hint", "持有空白地图时，右键进入取景模式", "Hold a blank map and press right click to frame a shot"],
  ["item-reach", "视距", "Reach"],
  ["dial-focal", "焦距", "Focal"],
  ["dial-light", "曝光", "Light"],
  ["dial-grain", "颗粒", "Grain"],
  ["dial-frame", "相框", "Frame"],
  ["tier-focal-wide", "广角", "Wide"],
  ["tier-focal-normal", "标准", "Standard"],
  ["tier-focal-tele", "望远", "Telephoto"],
  ["tier-light-low", "欠曝", "Under"],
  ["tier-light-high", "增亮", "Bright"],
  ["tier-grain-fine", "清晰", "Fine"],
  ["tier-grain-rough", "粗糙", "Coarse"],
  ["tier-frame-polaroid", "白框", "White border"],
  ["tier-frame-plain", "无边", "Borderless"],
  ["tier-frame-slide", "幻灯", "Slide"],
  ["view-title", "取景模式", "Framing"],
  ["view-closed", "取景模式已关闭", "Framing closed"],
  ["view-exited", "已退出取景模式，未拍摄", "Framing ended without a shot"],
  ["view-timeout", "取景超时，已退出取景模式", "Framing timed out and the camera was lowered"],
  ["view-camera-lowered", "相机已收起，本次未拍摄", "The camera was put away, so nothing was shot"],
  ["view-no-map", "背包中没有空白地图，无法冲印照片", "There is no blank map in your inventory, so nothing can be developed"],
  ["view-maps-out", "空白地图已用尽，照片未能冲印", "The blank maps are used up, so the photo was not developed"],
  ["view-too-wide", "取景范围过大，请降低焦距角度或拍摄距离", "The framing is too wide - lower the focal angle or the shooting distance"],
  ["tips-view-hint", "W/A/S/D 切换设置项 / 左键 调整数值 / 右键 拍摄 / Q 或 F 退出取景",
    "W/A/S/D switch the setting - left click changes it - right click shoots - Q or F exits"],
  ["tips-photo-frame", "照片放进展示框就是地图画", "A photo in an item frame becomes map art"],
  ["tips-blank-map", "空地图", "blank map"],
  ["shoot-snap", "已拍摄 - 正在冲印", "Shot taken - developing"],
  ["shoot-developed", "照片冲印完成 - 放入展示框即可呈现为地图画",
    "Photo developed - put it in an item frame and it becomes map art"],
  ["shoot-cooldown", "相机仍在回卷，请等待 %d 秒", "The camera is still winding on - wait %d more seconds"],
  ["shoot-still-developing", "上一张照片仍在冲印中", "The previous photo is still developing"],
  ["shoot-queue-full", "冲印队列已满，请稍后再试", "The developing queue is full - try again in a moment"],
  ["shoot-world-unreadable", "无法拍摄：当前位置的世界数据无法读取",
    "Cannot shoot - the world data here cannot be read"],
  ["shoot-no-map-id", "地图编号分配失败，本张照片未能冲印",
    "No map id could be allocated, so this photo was not developed"],
  ["shoot-bag-full-dropped", "背包已满，照片已掉落在脚边",
    "Your inventory is full, so the photo fell at your feet"],
  ["shoot-bag-full-lost", "背包已满，照片无处存放", "Your inventory is full and the photo had nowhere to go"],
  ["shoot-range-lower-reach", "取景范围超过上限，把 reach 调小再试",
    "The framing exceeds the limit - shorten the reach and try again"],
  ["shoot-range-lower-cells", "取景范围超过上限，请降低 reach 或 max-cells",
    "The framing exceeds the limit - lower reach or max-cells"],
  ["photo-title", "拍立得照片 #%id%", "Polaroid photo #%id%"],
  ["photo-ready", "照片 #%d 已就绪", "Photo #%d is ready."],
  ["photo-name-click", "点击此处命名", "Click here to name it"],
  ["photo-name-hover", "输入名字后按 Enter", "Type a name, then press Enter"],
  ["photo-name-charset", " - 字母、数字或下划线，最长 %d 个字符",
    " - letters, digits and underscore, up to %d characters"],
  ["photo-reprint-click", "点击这里重新冲印一份", "Click to develop another copy"],
  ["photo-status", "照片 #%d - 采样 %d ms - 渲染 %d ms - 命中 %d 条光线",
    "Photo #%1$d - sampling %2$d ms - render %3$d ms - %4$d rays"],
  ["photo-exported", " - 已导出 %s", " - exported as %s"],
  ["photo-png-failed", " - PNG 导出失败", " - the PNG export failed"],
  ["share-verb", " 分享了 ", " shared "],
  ["share-tag-photo", "照片", "photo"],
  ["share-click", "点击查看展示", "Click to view"],
  ["share-heading", "分享 ", "Share "],
  ["share-published", "已分享到聊天 - 别人点击这行就能查看",
    "Shared to chat - anyone can click the line to look"],
  ["share-expired", "这个分享已经过期了，请让对方再发一次",
    "That share has expired - ask them to send it again"],
  ["share-nothing-held", "手上没有可以分享的物品", "You are not holding anything to share"],
  ["share-console-nothing", "控制台没有手上的物品", "The console is not holding an item"],
  ["share-console-no-screen", "控制台没有界面可以打开", "The console has no screen to open"],
  ["share-photo-line", "照片 #%d - 拍摄 %s - %s", "Photo #%1$d - taken by %2$s - %3$s"],
  ["share-coords-line", "坐标 %s %d %d %d", "At %1$s %2$d %3$d %4$d"],
  ["share-light-line", "光线 焦距 %d° - 视距 %d - 颗粒 %d - 相框 %s",
    "Light focal %1$d degrees - reach %2$d - grain %3$d - frame %4$s"],
  ["share-camera-line", "相机 %s - 焦距 %d° - 视距 %d - 颗粒 %d - 曝光 %s - 相框 %s",
    "Camera %1$s - focal %2$d degrees - reach %3$d - grain %4$d - light %5$s - frame %6$s"],
  ["share-shutter-line", "快门冷却 %d 秒 - 冲印 %d tick", "Shutter cooldown %d s - developing %d ticks"],
  ["share-tag", "标签 %s", "Tag %s"],
  ["guard-camera-ingredient", "相机不能当材料 - 请用普通望远镜合成",
    "A camera cannot be used as an ingredient - craft with a plain spyglass"],
  ["cmd-title", "拍立得 Polaroid", "Polaroid"],
  ["cmd-reloaded", "配置与测色表已重载", "Config and colour table reloaded"],
  ["cmd-how-to-frame", "手持相机与空白地图，右键进入取景模式",
    "Hold the camera with a blank map and press right click to frame a shot"],
  ["cmd-framing-help", "取景模式中：W/A/S/D 轮换设置项 / 左键 调整当前项 / 右键 拍摄 / Q 或 F 退出",
    "Framing: W/A/S/D switch the setting - left click changes it - right click shoots - Q or F exits"],
  ["cmd-give", "/polaroid give [物品] [数量] - 领取 Camera 相机",
    "/polaroid give [item] [amount] - receive a Polaroid camera"],
  ["cmd-shoot", "/polaroid shoot - 不进取景，直接按一次快门",
    "/polaroid shoot - press the shutter once without framing"],
  ["cmd-sample", "/polaroid sample - 看准星对着的方块会洗成什么颜色",
    "/polaroid sample - show which map colour the block under the crosshair develops to"],
  ["cmd-dump", "/polaroid dump <世界 x y z 朝向 俯仰> [fov] [视距] - 定点拍一张并导出 PNG",
    "/polaroid dump <world x y z yaw pitch> [fov] [reach] - shoot from a fixed point and export a PNG"],
  ["cmd-list", "/polaroid list [页码] / print <编号或名字> / info / reload",
    "/polaroid list [page] / print <id or name> / info / reload"],
  ["cmd-name", "/polaroid name <编号或名字> <新名字> - 给照片起个英文名，之后按名字检索",
    "/polaroid name <id or name> <new name> - file a photo under a name you can search by"],
  ["cmd-find", "/polaroid find <名字或编号> - 查记录，物品丢了也能按索引重新冲印",
    "/polaroid find <name or id> - look up a record; the index can reprint a photo that was lost"],
  ["cmd-hd", "/polaroid hd <编号> - 按 hd.size 的画芯重渲一张高清照片挂到墙上",
    "/polaroid hd <id> - reprint a photo onto the larger painting declared by hd.size"],
  ["cmd-hdpack", "/polaroid hdpack - 查看/补写高清画芯的数据包状态",
    "/polaroid hdpack - show or rewrite the painting datapack"],
  ["cmd-share", "/share - 把手上的物品分享到聊天，别人点那行文字就能查看",
    "/share - share the held item to chat; others click the line to look at it"],
  ["cmd-console-no-item", "控制台不能拿物品", "The console cannot hold items"],
  ["cmd-console-no-inventory", "控制台没有背包，请在游戏里执行",
    "The console has no inventory - run this in game"],
  ["cmd-console-needs-coords", "控制台需要给出坐标：/polaroid dump <世界 x y z yaw pitch>",
    "The console needs coordinates: /polaroid dump <world x y z yaw pitch>"],
  ["cmd-in-game-only", "这条命令要在游戏里执行", "This command has to be run in game"],
  ["cmd-no-camera", "手上没有相机，先 /polaroid give",
    "You are not holding a camera - take one with /polaroid give"],
  ["use-find", "用法 /polaroid find <名字或编号>", "Usage /polaroid find <name or id>"],
  ["use-hd", "用法 /polaroid hd <编号或名字>", "Usage /polaroid hd <id or name>"],
  ["use-name", "用法 /polaroid name <编号或名字> <新名字>", "Usage /polaroid name <id or name> <new name>"],
  ["use-print", "用法 /polaroid print <编号或名字>", "Usage /polaroid print <id or name>"],
  ["use-view", "用法 /polaroid view <分享编号>", "Usage /polaroid view <share id>"],
  ["use-share", "用法 /share - 手持要分享的物品，不需要参数",
    "Usage /share - hold the item you want to share; it takes no arguments"],
  ["err-admin-permission", "没有 polaroid.admin 权限", "You need the polaroid.admin permission"],
  ["err-share-permission", "没有 polaroid.share 权限", "You need the polaroid.share permission"],
  ["err-shoot-permission", "没有 polaroid.shoot 权限", "You need the polaroid.shoot permission"],
  ["need-admin", "需要 polaroid.admin 权限", "The polaroid.admin permission is required"],
  ["need-give", "需要 polaroid.give 权限", "The polaroid.give permission is required"],
  ["need-name", "需要 polaroid.name 权限", "The polaroid.name permission is required"],
  ["pack-exported", "材质包已导出 plugins/Polaroid/camera-pack.zip",
    "Resource pack written to plugins/Polaroid/camera-pack.zip"],
  ["pack-host-it", "把它放到任意 HTTP 地址，再填进 config.yml 的 resources.pack-url",
    "Host it on any HTTP address, then put that address in resources.pack-url in config.yml"],
  ["pack-write-failed", "导出失败，检查 plugins/Polaroid 是否可写",
    "The export failed - check that plugins/Polaroid is writable"],
  ["pack-reload-tip", "客户端按 F3+T 重载资源才会换成新画面",
    "Clients need F3+T to reload resources before the new artwork appears"],
  ["lang-current", "当前语言 %s - 词条 %d 个 - 用法 /polaroid language <en|zh>",
    "Language %s - %d phrases - usage /polaroid language <en|zh>"],
  ["lang-switched", "界面语言已切换为 %s - 词条 %d 个", "Language switched to %s - %d phrases"],
  ["lang-unknown", "没有 %s 的语言表 - 内置 en 与 zh，自定义表放在 plugins/Polaroid/lang/<语言码>.yml",
    "There is no phrase table for %s - en and zh are built in, and custom tables belong in plugins/Polaroid/lang/<code>.yml"],
  ["hd-disabled", "config.yml 里 hd.enabled 是关的", "hd.enabled is switched off in config.yml"],
  ["hd-render-failed", "高清渲染失败了，细节在后台日志",
    "The high resolution render failed - the server log has the details"],
  ["hd-wall-too-small", "画芯已更新，但这面墙挂不住这么大的画",
    "The painting was updated, but this wall cannot hold one that large"],
  ["hd-restart-note", "画芯在插件启动时写进 world/datapacks，改过 hd.size 或 hd.slots 要重启一次",
    "Paintings are written into world/datapacks at startup - restart once after changing hd.size or hd.slots"],
  ["hd-reload-useless", "修改 hd.slots 或 hd.size 后需要重启服务端，/reload 不会重新扫描数据包目录",
    "Changing hd.slots or hd.size needs a server restart - /reload does not rescan the datapack folder"],
  ["hd-artwork-unwritable", "贴图没能写进数据包，检查 world/datapacks 是否可写",
    "The artwork could not be written into the datapack - check that world/datapacks is writable"],
  ["sample-no-block", "准星方向 96 格内没有不透明方块",
    "There is no solid block within 96 blocks of where you are looking"],
];

function walk(dir, out) {
  for (const entry of readdirSync(dir)) {
    const full = path.join(dir, entry);
    if (statSync(full).isDirectory()) {
      walk(full, out);
    } else if (full.endsWith(".java")) {
      out.push(full);
    }
  }
  return out;
}

const files = walk(path.resolve("src"), []);
const byChinese = new Map(PHRASES.map(([id, zh]) => [zh, id]));
let rewritten = 0;
for (const file of files) {
  const before = readFileSync(file, "utf8");
  let after = before;
  for (const [zh, id] of byChinese) {
    const needle = `t("${zh}"`;
    if (after.includes(needle)) {
      after = after.split(needle).join(`t("${id}"`);
    }
  }
  if (after !== before) {
    writeFileSync(file, after);
    rewritten++;
    console.log(`rewrote ${file}`);
  }
}

const dir = path.resolve("src/main/resources/lang");
mkdirSync(dir, { recursive: true });
for (const [index, name] of [[1, "zh"], [2, "en"]]) {
  const body = PHRASES.map(([id, zh, english]) => `"${id}": "${name === "zh" ? zh : english}"`)
    .join("\n");
  const header = name === "en"
    ? "# English wording. The key is a stable id, never the sentence itself, so rewording one language\n"
      + "# never breaks a lookup. English is also the fallback for any other language.\n"
    : "# 中文词条。key 是稳定索引，不是句子本身，改措辞不会让查找失效。\n";
  writeFileSync(path.join(dir, `${name}.yml`), header + body + "\n");
  console.log(`${name}.yml: ${PHRASES.length} entries`);
}
console.log(`files rewritten: ${rewritten}`);
