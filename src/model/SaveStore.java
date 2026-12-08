package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * {@link SaveData} 的落盘读写。
 *
 * <h2>位置</h2>
 * 默认 {@code $HOME/.mario-java-save}，可用系统属性 {@code -Dsmb.save=/path}
 * 覆盖（自测靠它重定向到临时目录，避免污染真实存档）。
 *
 * <h2>失败策略：静默降级，绝不抛</h2>
 * 存档是锦上添花：磁盘只读、目录不存在、文件被别的进程占住——任何一种都不该让游戏
 * 起不来或者崩在启动阶段。所以读失败当作「没有存档」，写失败只打一行日志。
 * 真正因为静默失败而丢数据是用户可接受的；因为存档坏了打不开游戏则不可接受。
 *
 * <h2>为什么不用 {@code Preferences} API</h2>
 * 它在 Linux 上落在 {@code ~/.java/.userPrefs}，字号/属性走 XML、还要过注册表式校验，
 * 手改不便、出问题难排查。一行纯文本足够表达「世界号 + 最高分」。
 */
public final class SaveStore {

    /** 覆盖存档路径的系统属性名。 */
    public static final String PATH_PROPERTY = "smb.save";

    private SaveStore() {
    }

    /** 默认存档路径：{@code -Dsmb.save} 优先，否则 {@code $HOME/.mario-java-save}。 */
    public static Path defaultPath() {
        String override = System.getProperty(PATH_PROPERTY);
        if (override != null && !override.isBlank()) {
            return Paths.get(override.trim());
        }
        return Paths.get(System.getProperty("user.home", "."), ".mario-java-save");
    }

    /** 读存档；没有文件、读不动、内容坏掉都返回 {@link SaveData#fresh()}。 */
    public static SaveData load(Path path) {
        try {
            if (!Files.isRegularFile(path)) {
                return SaveData.fresh();
            }
            return SaveData.decode(Files.readString(path, StandardCharsets.US_ASCII));
        } catch (IOException | RuntimeException e) {
            return SaveData.fresh();
        }
    }

    /**
     * 写存档。
     *
     * <p>先写同目录的 {@code .tmp} 再 {@code move} 覆盖：避免写到一半掉电留下半行文本，
     * 那会让下次 {@link #load} 读出个残缺值。{@code ATOMIC_MOVE} 在部分文件系统上不支持，
     * 退化成普通覆盖即可——最坏情况与直接写相同。
     *
     * @return true = 已落盘；false = 写失败（原因已打印，调用方无需处理）
     */
    public static boolean save(Path path, SaveData data) {
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        try {
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(tmp, data.encode(), StandardCharsets.US_ASCII);
            try {
                Files.move(tmp, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            System.out.println("[Save] 写入失败（游戏继续，只是不记进度）：" + e.getMessage());
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // 清理临时文件失败无所谓，反正下次会被覆盖
            }
            return false;
        }
    }
}
