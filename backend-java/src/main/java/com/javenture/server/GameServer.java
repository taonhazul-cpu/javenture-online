package com.javenture.server;

import com.javenture.ai.CombatDeathLogger;
import com.javenture.ai.HttpGeminiClient;
import com.javenture.ai.MonsterWeightReloader;
import com.javenture.ai.NpcBrainService;
import com.javenture.ai.RedisNpcMemoryStore;
import com.javenture.db.PostgresPlayerRepository;
import com.javenture.world.GameWorld;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Entry point for the Javenture Online Netty WebSocket game server.
 * Uses Java 21 Virtual Threads for the 20 Hz game loop and async task execution.
 */
public class GameServer {

    public static final int DEFAULT_PORT = 8080;
    public static final String WS_PATH = "/ws";

    private final int requestedPort;
    private final GameWorld world = new GameWorld();
    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();
    private final RedisNpcMemoryStore memoryStore;
    private final NpcBrainService npcBrainService;
    private final AtomicBoolean running = new AtomicBoolean(false);

    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;
    private Thread tickThread;

    public GameServer(int requestedPort) {
        this.requestedPort = requestedPort;
        String redisHost = System.getenv().getOrDefault("REDIS_HOST", "localhost");
        int redisPort = Integer.parseInt(System.getenv().getOrDefault("REDIS_PORT", "6379"));
        String geminiKey = System.getenv().getOrDefault("GEMINI_API_KEY", "");
        this.memoryStore = new RedisNpcMemoryStore(redisHost, redisPort);
        this.npcBrainService = new NpcBrainService(
                memoryStore,
                new HttpGeminiClient(geminiKey, virtualExecutor),
                virtualExecutor
        );
        this.world.setDeathLogger(new CombatDeathLogger(
                Path.of("..", "ai-pipeline", "output", "logs", "combat_deaths.jsonl"),
                virtualExecutor
        ));
        String dbUrl = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/javenture");
        String dbUser = System.getenv().getOrDefault("DB_USER", "postgres");
        String dbPass = System.getenv().getOrDefault("DB_PASSWORD", "postgres");
        this.world.setPlayerRepository(new PostgresPlayerRepository(dbUrl, dbUser, dbPass));
    }

    public void startAsync() throws InterruptedException {
        bossGroup = new NioEventLoopGroup(1);
        workerGroup = new NioEventLoopGroup();

        ServerBootstrap bootstrap = new ServerBootstrap();
        bootstrap.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        ChannelPipeline pipeline = ch.pipeline();
                        pipeline.addLast(new HttpServerCodec());
                        pipeline.addLast(new HttpObjectAggregator(65536));
                        pipeline.addLast(new WebSocketServerProtocolHandler(WS_PATH, null, true));
                        pipeline.addLast(new GameWebSocketHandler(world, virtualExecutor, npcBrainService));
                    }
                });

        serverChannel = bootstrap.bind(requestedPort).sync().channel();
        running.set(true);

        long tickIntervalMs = 1000L / GameWorld.TICK_RATE;
        double dtSeconds = 1.0 / GameWorld.TICK_RATE;

        tickThread = Thread.ofVirtual().name("game-tick-loop").start(() -> {
            long lastReloadMs = 0L;
            MonsterWeightReloader reloader = new MonsterWeightReloader(
                    Path.of("..", "ai-pipeline", "output", "models", "monster_weights.json"),
                    world
            );
            while (running.get()) {
                long nowMs = System.currentTimeMillis();
                if (nowMs - lastReloadMs >= 10_000L) {
                    reloader.reloadNow();
                    lastReloadMs = nowMs;
                }
                long startNs = System.nanoTime();
                world.tickAndBroadcast(dtSeconds);
                long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
                long sleepMs = Math.max(1L, tickIntervalMs - elapsedMs);
                try {
                    Thread.sleep(sleepMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        });

        System.out.println("[GameServer] Listening on ws://localhost:" + getBoundPort() + WS_PATH);
    }

    public void startAndBlock() throws InterruptedException {
        startAsync();
        try {
            serverChannel.closeFuture().sync();
        } finally {
            shutdown();
        }
    }

    public int getBoundPort() {
        if (serverChannel == null) {
            return requestedPort;
        }
        return ((InetSocketAddress) serverChannel.localAddress()).getPort();
    }

    public GameWorld getWorld() {
        return world;
    }

    public void shutdown() {
        running.set(false);
        if (tickThread != null) {
            tickThread.interrupt();
        }
        if (serverChannel != null) {
            serverChannel.close();
        }
        if (bossGroup != null) {
            bossGroup.shutdownGracefully();
        }
        if (workerGroup != null) {
            workerGroup.shutdownGracefully();
        }
        memoryStore.close();
        virtualExecutor.close();
    }

    public static void main(String[] args) throws InterruptedException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        new GameServer(port).startAndBlock();
    }
}
