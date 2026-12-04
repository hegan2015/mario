"""从 smbdis.asm 生成 SongData.java（定稿版）。

用法：python3 tools/gen_songs.py（在仓库根目录执行）

池边界取 `;unused space`（asm:16298，3 个 $ff 不属于任何曲目）。
断言：20 header / 1349 字节 / 8+8+33 表，任一不符即失败。
"""
import os
import re

ASM = "tools/ref/smbdis.asm"
OUT = "src/audio/SongData.java"

src = open(ASM, encoding="utf-8", errors="replace").read().split("\n")


def find(pred, start=0):
    for i in range(start, len(src)):
        if pred(src[i]):
            return i
    raise SystemExit("未找到目标行")


def hexb(tok):
    return int(tok.lstrip("$"), 16)


# ---------- 1. 三张索引表（asm:15965-15995） ----------
tbl_start = find(lambda l: l.strip() == "MusicHeaderData:")
tbl_end = find(lambda l: l.strip().startswith(";music headers"), tbl_start)

tables = {"event": [], "area": [], "ground": []}
sect = None
for raw in src[tbl_start:tbl_end]:
    body = raw.split(";")[0]
    tag = raw.split(";")[-1].strip() if ";" in raw else ""
    if tag == "event music":
        sect = "event"
    elif tag == "area music":
        sect = "area"
    elif tag == "ground level music layout":
        sect = "ground"
    if sect:
        tables[sect].extend(re.findall(r"([A-Za-z_0-9]+Hdr)-MHD", body))

assert len(tables["event"]) == 8, tables["event"]
assert len(tables["area"]) == 8, tables["area"]
assert len(tables["ground"]) == 33, len(tables["ground"])

# ---------- 2. header 定义（asm:16003-16024） ----------
hdr_start = find(lambda l: l.startswith("TimeRunningOutHdr:"))
hdr_end = find(lambda l: l.startswith("DeathMusHdr:"))
hdr_re = re.compile(
    r"^\s*([A-Za-z_0-9]+)\s*:\s*dc\.b\s+(\$[0-9a-fA-F]{2})\s*,\s*<([A-Za-z_0-9]+)\s*,"
    r"\s*>([A-Za-z_0-9]+)\s*,\s*(\$[0-9a-fA-F]{2})\s*,\s*(\$[0-9a-fA-F]{2})"
    r"(?:\s*,\s*(\$[0-9a-fA-F]{2}))?")

headers = []
for ln in range(hdr_start, hdr_end + 1):
    m = hdr_re.match(src[ln])
    if not m:
        continue
    name, lenofs, lo, hi, tri, sq1, noise = m.groups()
    assert lo == hi, name
    headers.append({
        "name": name, "lenOfs": hexb(lenofs), "label": lo,
        "tri": hexb(tri), "sq1": hexb(sq1),
        "noise": hexb(noise) if noise else None,
    })
assert len(headers) == 20, len(headers)

# 5 字节 header 的第 6 字节：ROM 无条件读 6 字节（asm:15680），缺省即下一个 header 首字节。
for i, h in enumerate(headers):
    if h["noise"] is None:
        h["noise"] = headers[i + 1]["lenOfs"] if i + 1 < len(headers) else 0

# ---------- 3. 字节池（Star_CloudMData .. ;unused space） ----------
pool_start = find(lambda l: l.startswith("Star_CloudMData:"))
pool_end = find(lambda l: l.strip().startswith(";unused space"), pool_start)
assert pool_end > pool_start

pool = []
labels = {}
label_re = re.compile(r"^([A-Za-z_0-9]+):")
for ln in range(pool_start, pool_end):
    body = src[ln].split(";")[0]
    lm = label_re.match(src[ln])
    if lm and lm.group(1) not in labels:
        labels[lm.group(1)] = len(pool)
    for tok in re.findall(r"\$([0-9a-fA-F]{2})", body):
        pool.append(int(tok, 16))

assert len(pool) == 1349, "字节池应为 1349 字节，实际 %d" % len(pool)
for h in headers:
    assert h["label"] in labels, h["label"]

bad = []
for h in headers:
    base = labels[h["label"]]
    if h["sq1"] > 0 and pool[base + h["sq1"] - 1] != 0x00:
        bad.append(h["name"])

# ---------- 4. 生成 Java ----------
def const(hname):
    return hname.replace("Hdr", "").upper()


L = ["package audio;", ""]
L.append("/**")
L.append(" * 全部曲目数据，由 {@code tools/gen_songs.py} 从 smbdis.asm 自动生成。")
L.append(" *")
L.append(" * <p>字节池逐字节照抄 asm:16053-16297（{@code Star_CloudMData}..{@code VictoryMusData}，")
L.append(" * 1349 字节，不含 asm:16298 的 3 字节 unused space），header 照抄 asm:16003-16024，")
L.append(" * 索引表照抄 asm:15965-15995。禁止手改，改脚本重生成。")
L.append(" *")
L.append(" * <p>偏移语义（asm:15667-15681 {@code LoadHeader}）：所有通道偏移都相对曲目开头")
L.append(" * （sq2 起点）。两个特殊值照 ROM 行为：")
L.append(" * <ul>")
L.append(" *   <li>{@code sq1 < 0}：header 偏移为 {@code $00}，方波1 整条通道跳过（asm:15765）</li>")
L.append(" *   <li>{@code tri == sq2}：header 偏移为 {@code $00}，三角波与方波2 共用数据流")
L.append(" *       （asm:15812 无零值判断），地下关即如此</li>")
L.append(" * </ul>")
L.append(" */")
L.append("public final class SongData {")
L.append("")
L.append("    private SongData() {}")
L.append("")
L.append("    /** 一曲的通道偏移与长度表偏移。{@code sq1 < 0} 表示该通道不播放。 */")
L.append("    public record Song(String name, int sq2, int sq1, int tri, int noise, int lenOfs) {}")
L.append("")
L.append("    /** 字节池总长。 */")
L.append("    public static final int POOL_SIZE = %d;" % len(pool))
L.append("")
L.append("    /** 曲目原始字节，下标即绝对偏移。 */")
L.append("    public static final int[] POOL = {")
for i in range(0, len(pool), 12):
    L.append("        " + ", ".join("0x%02x" % b for b in pool[i:i + 12]) + ",")
L.append("    };")
L.append("")
L.append("    // ---- 曲目起点偏移 ----")
for lab, off in sorted(labels.items(), key=lambda kv: kv[1]):
    L.append("    public static final int %s = %d;" % (lab.upper(), off))
L.append("")
L.append("    // ---- 20 个曲目 header（asm:16003-16024） ----")
for h in headers:
    base = labels[h["label"]]
    sq1 = -1 if h["sq1"] == 0 else base + h["sq1"]
    L.append("    public static final Song %s = new Song(\"%s\", %d, %d, %d, %d, 0x%02x);"
             % (const(h["name"]), h["name"], base, sq1, base + h["tri"],
                base + h["noise"], h["lenOfs"]))

# SilenceHdr 只有 4 字节（asm:16008），上面的正则要求 6 字节因而漏掉，
# 但 EVENT_INDEX/AREA_INDEX 都引用 SILENCE，必须补声明。
# 按 ROM 语义：sq2/tri/noise 都指向 SilenceData，sq1 偏移 $00 表示该通道跳过
# （asm:15765-15766），故记 -1。
_sil = labels["SilenceData"]
L.append("    public static final Song SILENCE = "
         "new Song(\"SilenceHdr\", %d, -1, %d, %d, 0x08);" % (_sil, _sil, _sil))
L.append("")
for key, jname, doc in (
        ("event", "EVENT_INDEX", "事件曲索引 8 项（asm:15966-15973）"),
        ("area", "AREA_INDEX", "区域曲索引 8 项（asm:15975-15982）"),
        ("ground", "GROUND_LAYOUT", "地面关循环 33 项（asm:15984-15993）")):
    L.append("    /** %s。 */" % doc)
    L.append("    public static final Song[] %s = {" % jname)
    for nm in tables[key]:
        L.append("        %s," % const(nm))
    L.append("    };")
    L.append("")
L.append("    /** 全部曲目，按 header 顺序。 */")
L.append("    public static final Song[] ALL = {")
for h in headers:
    L.append("        %s," % const(h["name"]))
L.append("    };")
L.append("")
L.append("}")

os.makedirs(os.path.dirname(OUT), exist_ok=True)
open(OUT, "w", encoding="utf-8").write("\n".join(L) + "\n")

print("写入 %s" % OUT)
print("  字节池 %d 字节，标签 %d 个，header %d 个" % (len(pool), len(labels), len(headers)))
print("  事件曲 %d / 区域曲 %d / 地面关循环 %d"
      % (len(tables["event"]), len(tables["area"]), len(tables["ground"])))
if bad:
    print("  共享数据（sq1 前一字节非 $00，ROM 原样）：%s" % ", ".join(bad))
