#!/usr/bin/env python3
"""从 smbdis.asm 提取全部 34 个 area 的关卡/敌人对象流，生成 Java 源文件。

为什么用工具生成而不是手抄：
    34 张关卡表 + 34 张敌人表，共约 2000 字节。手抄错一个字节，
    关卡布局就错了，且极难发现。工具生成可重复、可校验。

输出顺序（必须与反汇编的地址表严格一致，否则寻址全错）：
    LEVELS : AreaDataAddrLow 的顺序（smbdis.asm:4507）
             Water1-3, Ground1-22, Underground1-3, Castle1-6   -> 下标 0..33
    ENEMY  : EnemyDataAddrLow 的顺序（smbdis.asm:4488）
             Castle1-6, Ground1-22, Underground1-3, Water1-3   -> 下标 0..33

终止符：关卡流 $fd（LEVEL_END），敌人流 $ff（ENEMY_END）。
读到终止符即截断，避免把后面的注释区字节（如 L_WaterArea3 之后的
"unused space dc.b $ff"）误算进表里。

用法：
    python3 tools/gen_level_data.py          # 生成 Java
    python3 tools/gen_level_data.py --check  # 只校验，不落盘
"""

import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ASM = os.path.join(HERE, 'ref', 'smbdis.asm')
OUT_JAVA = os.path.join(HERE, '..', 'src', 'model', 'LevelData.java')

LEVEL_END = 0xFD
ENEMY_END = 0xFF

# AreaDataAddrLow 顺序（smbdis.asm:4507）
LEVEL_ORDER = (
    ['WaterArea%d' % i for i in (1, 2, 3)]
    + ['GroundArea%d' % i for i in range(1, 23)]
    + ['UndergroundArea%d' % i for i in (1, 2, 3)]
    + ['CastleArea%d' % i for i in (1, 2, 3, 4, 5, 6)]
)

# EnemyDataAddrLow 顺序（smbdis.asm:4488）
ENEMY_ORDER = (
    ['CastleArea%d' % i for i in range(1, 7)]
    + ['GroundArea%d' % i for i in range(1, 23)]
    + ['UndergroundArea%d' % i for i in (1, 2, 3)]
    + ['WaterArea%d' % i for i in (1, 2, 3)]
)

LABEL_RE = re.compile(r'^(L_|E_)(\w+Area\d+):')
DCB_RE = re.compile(r'^\s*dc\.b\b(.*)$')
TOK_RE = re.compile(r'\$([0-9A-Fa-f]{2})')


def parse(path):
    """扫描 asm，收集每张表的字节（读到终止符即截断）。"""
    tables = {}
    cur = None
    term = None
    with open(path, encoding='utf-8', errors='replace') as f:
        for line in f:
            m = LABEL_RE.match(line)
            if m:
                cur = m.group(2)
                term = LEVEL_END if m.group(1) == 'L_' else ENEMY_END
                tables[cur] = []
                continue
            if cur is None:
                continue
            m = DCB_RE.match(line)
            if not m:
                continue
            for hexv in TOK_RE.findall(m.group(1)):
                v = int(hexv, 16)
                tables[cur].append(v)
                if v == term:
                    cur = None
                    break
    return tables


def collect(tables, order, kind, term):
    out = []
    missing = []
    for name in order:
        data = tables.get(name)
        if not data:
            missing.append(name)
            out.append([])
            continue
        out.append(data)
    if missing:
        raise SystemExit('%s 表缺失或为空: %s' % (kind, ', '.join(missing)))

    bad = []
    for name, data in zip(order, out):
        if data[-1] != term:
            bad.append('%s 末字节 = $%02x（应为 $%02x）' % (name, data[-1], term))
    if bad:
        raise SystemExit('%s 表终止符错误:\n  %s' % (kind, '\n  '.join(bad)))
    return out


def java_array(field, tables, order, note):
    """生成 Java 的 byte[][] 字面量。"""
    parts = ['    /** %s。下标顺序与 %s 一致。 */' % (note, 'AreaDataAddrLow'
                                                     if field == 'LEVELS'
                                                     else 'EnemyDataAddrLow')]
    parts.append('    static final byte[][] %s = {' % field)
    for idx, (name, data) in enumerate(zip(order, tables)):
        parts.append('        // [%d] %s  %d 字节' % (idx, name, len(data)))
        parts.append('        {')
        for i in range(0, len(data), 12):
            chunk = data[i:i + 12]
            body = ', '.join('(byte) 0x%02x' % b for b in chunk)
            parts.append('            %s,' % body)
        parts.append('        },')
    parts.append('    };')
    return '\n'.join(parts)


def main():
    check_only = '--check' in sys.argv

    tables = parse(ASM)
    levels = collect(tables, LEVEL_ORDER, '关卡', LEVEL_END)
    enemies = collect(tables, ENEMY_ORDER, '敌人', ENEMY_END)

    total_lv = sum(len(x) for x in levels)
    total_en = sum(len(x) for x in enemies)
    print('关卡表 %d 张，共 %d 字节' % (len(levels), total_lv))
    print('敌人表 %d 张，共 %d 字节' % (len(enemies), total_en))
    print('关卡表长度: %s' % ', '.join(str(len(x)) for x in levels))
    print('敌人表长度: %s' % ', '.join(str(len(x)) for x in enemies))

    if check_only:
        print('校验通过（未落盘）')
        return

    src = '''package model;

/**
 * 全部 34 个 area 的原始对象流数据，<b>由 {@code tools/gen_level_data.py} 从
 * {@code tools/ref/smbdis.asm} 自动生成，请勿手改</b>。
 *
 * <p>下标顺序严格照抄反汇编的地址表，寻址由 {@link AreaAddress} 完成：
 * <ul>
 *   <li>{@link #LEVELS} 对应 {@code AreaDataAddrLow}（smbdis.asm:4507）：<br>
 *       Water1-3, Ground1-22, Underground1-3, Castle1-6</li>
 *   <li>{@link #ENEMY} 对应 {@code EnemyDataAddrLow}（smbdis.asm:4488）：<br>
 *       Castle1-6, Ground1-22, Underground1-3, Water1-3</li>
 * </ul>
 */
final class LevelData {

    private LevelData() {}

%s

%s
}
''' % (java_array('LEVELS', levels, LEVEL_ORDER, '关卡对象流'),
       java_array('ENEMY', enemies, ENEMY_ORDER, '敌人对象流'))

    with open(OUT_JAVA, 'w', encoding='utf-8') as f:
        f.write(src)
    print('已写出 %s' % os.path.normpath(OUT_JAVA))


if __name__ == '__main__':
    main()
