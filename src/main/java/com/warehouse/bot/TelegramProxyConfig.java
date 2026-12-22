package com.warehouse.bot;

import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.OkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.longpolling.TelegramBotsLongPollingApplication;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.io.IOException;
import java.time.Duration;

@Configuration
@EnableScheduling
public class TelegramProxyConfig {

    @Bean
    public OkHttpClient telegramOkHttpClient(DynamicProxyManager dynamicProxyManager) {
        return new OkHttpClient.Builder()
                .proxySelector(dynamicProxyManager)
                .connectTimeout(Duration.ofSeconds(5))
                .readTimeout(Duration.ofSeconds(25))
                .writeTimeout(Duration.ofSeconds(8))
                .addInterceptor(chain -> {
                    try {
                        return chain.proceed(chain.request());
                    } catch (IOException e) {
                        dynamicProxyManager.markDead(dynamicProxyManager.getCurrentActiveAddress());
                        return chain.proceed(chain.request());
                    }
                })
                .build();
    }

    @Bean
    public TelegramClient telegramClient(
            @Value("${telegram.bot.token}") String botToken,
            OkHttpClient telegramOkHttpClient) {
        return new OkHttpTelegramClient(telegramOkHttpClient, botToken);
    }

    @Bean(destroyMethod = "close")
    public TelegramBotsLongPollingApplication telegramBotsApplication(OkHttpClient telegramOkHttpClient) {
        return new TelegramBotsLongPollingApplication(ObjectMapper::new, () -> telegramOkHttpClient);
    }
}
