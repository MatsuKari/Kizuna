package matsukari.kizuna;

import java.util.concurrent.TimeUnit;

import io.netty.channel.EventLoop;
import net.minecraft.network.NetworkManager;

/**
 * Forge switches a connection to the "play" protocol on the server thread while "login success" may still be waiting on
 * the network thread. When the network thread loses that race the packet has no id any more and the player is thrown out
 * with "Can't serialize unregistered packet". Letting the network thread finish what it already has closes the gap.
 */
public final class LoginFix {
    private LoginFix() {}

    public static void settle(NetworkManager manager) {
        EventLoop loop = manager.channel().eventLoop();
        if (loop.inEventLoop() || loop.isShuttingDown()) return;
        try {
            loop.submit(() -> {}).await(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
