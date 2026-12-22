package com.warehouse.bot;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.*;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
@Component
public class DynamicProxyManager extends ProxySelector {

    private static final List<String> PROXY_SOURCES = List.of(
            "https://" + String.join(".", "cdn", "jsdelivr", "net") + "/gh/monosans/proxy-list@main/proxies/http.txt",
            "https://" + String.join(".", "api", "proxyscrape", "com") + "/v2/?request=displayproxies&protocol=http&timeout=5000&country=all"
    );

    private final boolean proxyEnabled;
    private final String botToken;
    private final AtomicReference<Proxy> activeProxy = new AtomicReference<>(Proxy.NO_PROXY);
    private final List<InetSocketAddress> workingPool = new CopyOnWriteArrayList<>();

    public DynamicProxyManager(
            @Value("${telegram.proxy.enabled:true}") boolean proxyEnabled,
            @Value("${telegram.bot.token}") String botToken) {
        this.proxyEnabled = proxyEnabled;
        this.botToken = botToken;
    }

    @PostConstruct
    public void init() {
        if (!proxyEnabled) {
            log.info("Прокси отключен в настройках, работаем напрямую.");
            return;
        }
        refreshAndSelectBestProxy();
    }

    @Scheduled(fixedDelay = 1800_000, initialDelay = 1800_000)
    public void scheduledRefresh() {
        if (proxyEnabled) {
            refreshAndSelectBestProxy();
        }
    }
    public void refreshAndSelectBestProxy() {
        log.info("🔄 Загружаю свежий список HTTP-прокси...");
        List<InetSocketAddress> candidates = fetchCandidates();
        if (candidates.isEmpty()) {
            log.warn("⚠️ Не удалось скачать список прокси.");
            return;
        }

        List<InetSocketAddress> batch = candidates.subList(0, Math.min(200, candidates.size()));
        List<InetSocketAddress> alive = new CopyOnWriteArrayList<>();

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (InetSocketAddress addr : batch) {
                futures.add(executor.submit(() -> {
                    if (isTelegramReachable(addr)) {
                        alive.add(addr);
                        if (activeProxy.get() == Proxy.NO_PROXY) {
                            activeProxy.set(new Proxy(Proxy.Type.HTTP, addr));
                            log.info("✅ Найден рабочий HTTP-прокси для Telegram: {}:{}", addr.getHostString(), addr.getPort());
                        }
                    }
                }));
            }
            for (Future<?> f : futures) {
                try {
                    f.get(8, TimeUnit.SECONDS);
                } catch (Exception ignored) {}
            }
        }

        if (!alive.isEmpty()) {
            workingPool.clear();
            workingPool.addAll(alive);
            activeProxy.set(new Proxy(Proxy.Type.HTTP, alive.get(0)));
            log.info("🚀 Пул живых прокси обновлён: {} шт. Активный: {}", alive.size(), alive.get(0));
        } else {
            log.error("❌ Ни один из 200 HTTP-прокси не ответил.");
        }
    }

    private List<InetSocketAddress> fetchCandidates() {
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(10))
                .readTimeout(Duration.ofSeconds(10))
                .build();

        for (String url : PROXY_SOURCES) {
            Request req = new Request.Builder().url(url).build();
            try (Response resp = client.newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) continue;
                String body = resp.body().string();
                List<InetSocketAddress> result = new ArrayList<>();
                for (String line : body.split("\\r?\\n")) {
                    String clean = line.trim();
                    if (clean.contains(":")) {
                        String[] parts = clean.split(":");
                        try {
                            result.add(new InetSocketAddress(parts[0], Integer.parseInt(parts[1])));
                        } catch (NumberFormatException ignored) {}
                    }
                }
                if (!result.isEmpty()) {
                    log.info("📥 Скачано {} кандидатов HTTP-прокси с: {}", result.size(), url);
                    return result;
                }
            } catch (Exception e) {
                log.warn("Источник {} недоступен ({}), пробую следующий...", url, e.getMessage());
            }
        }
        return List.of();
    }

    private boolean isTelegramReachable(InetSocketAddress addr) {
        Proxy testProxy = new Proxy(Proxy.Type.HTTP, addr);
        OkHttpClient testClient = new OkHttpClient.Builder()
                .proxy(testProxy)
                .connectTimeout(Duration.ofSeconds(4))
                .readTimeout(Duration.ofSeconds(4))
                .build();

        String tgHost = String.join(".", "api", "telegram", "org");
        String checkUrl = "https://" + tgHost + "/bot" + botToken + "/getMe";
        Request req = new Request.Builder().url(checkUrl).build();
        try (Response resp = testClient.newCall(req).execute()) {
            return resp.isSuccessful();
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public List<Proxy> select(URI uri) {
        if (!proxyEnabled) return List.of(Proxy.NO_PROXY);
        return List.of(activeProxy.get());
    }

    @Override
    public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
        log.warn("⚠️ Прокси {} отвалился ({}), переключаюсь на резервный...", sa, ioe.getMessage());
        if (sa instanceof InetSocketAddress failedAddr) {
            workingPool.remove(failedAddr);
        }
        if (!workingPool.isEmpty()) {
            InetSocketAddress next = workingPool.get(0);
            activeProxy.set(new Proxy(Proxy.Type.HTTP, next));
            log.info("🔁 Переключено на резервный прокси: {}", next);
        } else {
            activeProxy.set(Proxy.NO_PROXY);
        }
    }
    public InetSocketAddress getCurrentActiveAddress() {
        Proxy p = activeProxy.get();
        if (p != null && p.address() instanceof InetSocketAddress addr) {
            return addr;
        }
        return workingPool.isEmpty() ? null : workingPool.get(0);
    }

    public void markDead(InetSocketAddress deadAddr) {
        if (deadAddr == null) return;
        workingPool.remove(deadAddr);
        if (!workingPool.isEmpty()) {
            InetSocketAddress next = workingPool.get(0);
            activeProxy.set(new Proxy(Proxy.Type.HTTP, next));
            log.info("⚡ Переключено на резервный прокси: {}", next);
        }
    }

}
