#!/usr/bin/env python3
"""从 smbdis.asm 提取全部 34 个 area 的关卡/敌人对象流，生成 Java 源文件。

为什么用工具生成而不是手抄：
    34 张关卡表 + 34 张敌人表，共约 2000 个字节。手抄错一个字节，
    关卡布局就错了，而且极难发现。工具生成可重复、可校验。

输出顺序（必须与反汇编的地址表严格一致，否则寻址全错）：
    LEVELS : AreaDataAddrLow 的顺序
             Water1-3, Ground1-22, Underground1-3, Castle1-6
    ENEMY  : EnemyDataAddrLow 的顺序
             Castle1-6, Ground1-22, Underground1-3, Water1-3

用法：
    python3 tools/extract_all_levels.py          # 生成 Java
    python3 tools/extract_all_levels.py --check  # 只校验，不落盘
"""

import re
import sys

ASM = 'tools/ref/smbdis.asm'
OUT_JAVA = 'src/model/LevelData.java'

# 与 AreaDataAddrLow 完全同序（smbdis.asm:4507）
LEVEL_ORDER = (
    ['L_WaterArea%d' % i for i in range(1, 4)] +
    ['L_GroundArea%d' % i for i in range(1, 23)] +
    ['L_UndergroundArea%d' % i for i in range(1, 4)] +
    ['L_CastleArea%d' % i for i in range(1, 7)]
)

# 与 EnemyDataAddrLow 完全同序（smbdis.asm:4488）
ENEMY_ORDER = (
    ['E_CastleArea%d' % i for i in range(1, 7)] +
    ['E_GroundArea%d' % i for i in range(1, 23)] +
    ['E_UndergroundArea%d' % i for i in range(1, 4)] +
    ['E_WaterArea%d' % i for i in range(1, 4)]
)

LABEL_RE = re.compile(r'^([A-Za-z_][A-Za-z0-9_]*):')
DCB_RE = re.compile(r'^\s*dc\.b\s+(.+)$')


def parse(asm_path, wanted):
    """返回 {label: [字节...]}，只解析 wanted 里的标号。

    必须按标号过滤：文件里还有大量 `dc.b <SomeLabel` 形式的地址表，
    那不是字节数据，一并解析会误判。
    """
    tables = {}
    cur = None
    with open(asm_path, encoding='utf-8', errors='replace') as f:
        for line in f:
            # 去掉行尾注释，避免把说明文字当数据
            code = line.split(';', 1)[0].rstrip()
            if not code:
                continue
            m = LABEL_RE.match(code)
            if m:
                cur = m.group(1)
                continue
            m = DCB_RE.match(code)
            if m and cur in wanted:
                for tok in m.group(1).split(','):
                    tok = tok.strip()
                    if not tok:
                        continue
                    if not tok.startswith('$'):
                        raise ValueError('%s 里出现非 $ 字面量: %r' % (cur, tok))
                    vals = tables.setdefault(cur, [])
                    if vals and vals[-1] in (0xfd, 0xff):
                        continue  # 已读到终止符，后面是填充数据，丢弃
                    vals.append(int(tok[1:], 16))
    return tables


def collect(tables, order, kind):
    missing = [n for n in order if n not in tables]
    if missing:
        raise SystemExit('%s 缺少表: %s' % (kind, ', '.join(missing)))
    return [tables[n] for n in order]


def java_array(name, rows, comment_prefix):
    out = []
    out.append('    /** %s（顺序与反汇编地址表一致，共 %d 张）。 */' % (comment_prefix, len(rows)))
    out.append('    static final byte[][] %s = {' % name)
    for row in rows:
        body = ', '.join('(byte) 0x%02x' % b for b in row)
        out.append('        { %s },' % body)
    out.append('    };')
    return '\n'.join(out)


def main():
    check_only = '--check' in sys.argv

    tables = parse(ASM, set(LEVEL_ORDER) | set(ENEMY_ORDER))
    levels = collect(tables, LEVEL_ORDER, '关卡')
    enemies = collect(tables, ENEMY_ORDER, '敌人')

    # 健全性检查：每张表都应以 $fd 结尾，且长度合理
    bad = []
    for name, data in list(zip(LEVEL_ORDER, levels)) + list(zip(ENEMY_ORDER, enemies)):
        if not data:
            bad.append('%s 空表' % name)
        elif data[-1] != 0xfd:
            bad.append('%s 末字节 = $%02x（应为 $fd）' % (name, data[-1]))
    if bad:
        raise SystemExit('数据校验失败:\n  ' + '\n  '.join(bad))

    total_lv = sum(len(x) for x in levels)
    total_en = sum(len(x) for x in enemies)
    print('关卡表 %d 张，共 %d 字节' % (len(levels), total_lv))
    print('敌人表 %d 张，共 %d 字节' % (len(enemies), total_en))

    if check_only:
        print('--check：仅校验，未写文件。')
        return

    src = '''package model;

/**
 * 全部 34 个 area 的关卡与敌人对象流（由 {@code tools/extract_all_levels.py} 自动生成）。
 *
 * <p><b>不要手工编辑本文件</b>：改动会被下次生成覆盖。数据源为公开反汇编
 * {@code tools/ref/smbdis.asm}，工具已校验每张表以 {@code $fd} 结尾。
 *
 * <p>数组顺序不是关卡编号顺序，而是<b>反汇编地址表的顺序</b>：
 * <ul>
 *   <li>{@link #LEVELS} 对应 {@code AreaDataAddrLow}（smbdis.asm:4507）：<br>
 *       Water1-3, Ground1-22, Underground1-3, Castle1-6</li>
 *   <li>{@link #ENEMY} 对应 {@code EnemyDataAddrLow}（smbdis.asm:4488）：<br>
 *       Castle1-6, Ground1-22, Underground1-3, Water1-3</li>
 * </ul>
 * 寻址必须配合 {@code AreaDataHOffsets}/{@code EnemyAddrHOffsets}，
 * 见 {@link AreaAddress}。
 */
final class LevelData {

    private LevelData() {}

%s

%s
}
''' % (java_array('LEVELS', levels, '关卡对象流'),
       java_array('ENEMY', enemies, '敌人对象流'))

    with open(OUT_JAVA, 'w', encoding='utf-8') as f:
        f.write(src)
    print('已写出 %s' % OUT_JAVA)


if __name__ == '__main__':
    main()
