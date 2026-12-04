package audio;

/**
 * 音乐试听入口（不是游戏的一部分）。
 *
 * <p>用法：{@code ./run.sh --music} 或
 * {@code java -cp out audio.MusicDemo}，Ctrl-C 停止。
 *
 * <p>为什么单独留一个入口：音乐目前还没接进 {@code ui.MarioGame}，
 * 想听效果时不必为了确认音色去改游戏主循环。
 */
public final class MusicDemo {

    private MusicDemo() {}

    public static void main(String[] args) throws Exception {
        MusicPlayer player = MusicPlayer.groundLoop();
        System.out.println("播放地面关 33 段循环，Ctrl-C 停止。");
        player.start();
        // 主线程保持存活，直到被中断
        try {
            while (player.isRunning()) {
                Thread.sleep(500);
            }
        } catch (InterruptedException e) {
            player.stop();
            System.out.println("\n已停止。");
        }
    }
}
