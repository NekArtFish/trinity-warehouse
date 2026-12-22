package com.warehouse.bot;

import com.warehouse.domain.entity.Client;
import com.warehouse.domain.entity.User;
import com.warehouse.repository.UserRepository;
import com.warehouse.service.importer.PriceImportService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;
import org.telegram.telegrambots.longpolling.starter.SpringLongPollingBot;
import org.telegram.telegrambots.longpolling.util.LongPollingSingleThreadUpdateConsumer;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.GetFile;
import org.telegram.telegrambots.meta.api.methods.send.SendDocument;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Document;
import org.telegram.telegrambots.meta.api.objects.File;
import org.telegram.telegrambots.meta.api.objects.InputFile;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.KeyboardRow;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
public class WarehouseTelegramBot implements SpringLongPollingBot, LongPollingSingleThreadUpdateConsumer {

    private static final Pattern ITEM_QTY_PATTERN = Pattern.compile("^(.+?)\\s+(\\d+)$");

    private final String botToken;
    private final TelegramClient telegramClient;
    private final UserRepository userRepository;
    private final PriceImportService priceImportService;
    private final BotDialogService botDialogService;

    public WarehouseTelegramBot(
            @Value("${telegram.bot.token}") String botToken,
            TelegramClient telegramClient,
            UserRepository userRepository,
            PriceImportService priceImportService,
            BotDialogService botDialogService) {
        this.botToken = botToken;
        this.telegramClient = telegramClient;
        this.userRepository = userRepository;
        this.priceImportService = priceImportService;
        this.botDialogService = botDialogService;
    }

    @Override
    public String getBotToken() {
        return botToken;
    }

    @Override
    public LongPollingUpdateConsumer getUpdatesConsumer() {
        return this;
    }
    @Override
    public void consume(Update update) {
        try {
            if (update.hasMessage()) {
                var msg = update.getMessage();
                long chatId = msg.getChatId();
                var tgUser = msg.getFrom();

                User user = getOrCreateUser(tgUser.getId(), tgUser.getUserName(),
                        (tgUser.getFirstName() + " " + (tgUser.getLastName() != null ? tgUser.getLastName() : "")).trim());

                if (msg.hasDocument()) {
                    handleExcelUpload(chatId, msg.getDocument());
                    return;
                }

                if (msg.hasText()) {
                    String text = msg.getText().trim();
                    if ("/start".equals(text) || "/menu".equals(text) || "🏠 Главное меню".equals(text)) {
                        sendMainMenu(chatId, user);
                        return;
                    }

                    Matcher m = ITEM_QTY_PATTERN.matcher(text);
                    if (m.matches() && botDialogService.findActiveDraft(user).isPresent()) {
                        String query = m.group(1).trim();
                        int qty = Integer.parseInt(m.group(2));
                        String cartResponse = botDialogService.addItemToActiveDraft(user, query, qty);

                        InlineKeyboardMarkup submitKb = InlineKeyboardMarkup.builder()
                                .keyboardRow(new InlineKeyboardRow(
                                        InlineKeyboardButton.builder()
                                                .text("✅ Оформить заказ и получить Excel")
                                                .callbackData("SUBMIT_ORDER")
                                                .build()
                                ))
                                .build();
                        sendMarkdownWithKeyboard(chatId, cartResponse + "\n\nНапиши ещё позицию (например: `ананас 5`) или нажми кнопку ниже:", submitKb);
                        return;
                    }

                    String searchResult = botDialogService.searchStockByQuery(text);
                    sendMarkdown(chatId, searchResult);
                }
            } else if (update.hasCallbackQuery()) {
                var callback = update.getCallbackQuery();
                long chatId = callback.getMessage().getChatId();
                String data = callback.getData();
                var tgUser = callback.getFrom();

                try {
                    telegramClient.execute(AnswerCallbackQuery.builder()
                            .callbackQueryId(callback.getId())
                            .build());
                } catch (Exception ignored) {}

                User user = getOrCreateUser(tgUser.getId(), tgUser.getUserName(),
                        (tgUser.getFirstName() + " " + (tgUser.getLastName() != null ? tgUser.getLastName() : "")).trim());

                if ("CATALOG".equals(data)) {
                    sendMarkdown(chatId, "📦 *Поиск остатков и цен*\n\nНапиши название вкуса или линейки (например: `арбуз` или `ананас`).");
                } else if ("CLIENTS".equals(data)) {
                    handleShowClients(chatId, user);
                } else if ("NEW_ORDER".equals(data)) {
                    handleStartOrder(chatId, user);
                } else if (data.startsWith("SELECT_CLIENT:")) {
                    Long clientId = Long.parseLong(data.substring("SELECT_CLIENT:".length()));
                    String draftText = botDialogService.startNewDraftOrderMessage(user, clientId);
                    sendMarkdown(chatId, draftText);
                } else if ("SUBMIT_ORDER".equals(data)) {
                    handleSubmitOrder(chatId, user);
                }
            }
        } catch (Exception e) {
            log.error("Ошибка обработки апдейта Telegram", e);
        }
    }

    private void handleSubmitOrder(long chatId, User user) {
        try {
            var exported = botDialogService.submitActiveDraftAndExport(user);
            InputFile inputFile = new InputFile(new ByteArrayInputStream(exported.content()), exported.fileName());
            telegramClient.execute(SendDocument.builder()
                    .chatId(chatId)
                    .document(inputFile)
                    .caption(exported.caption())
                    .parseMode("Markdown")
                    .build());
        } catch (Exception e) {
            log.error("Ошибка оформления заказа", e);
            sendText(chatId, "❌ Не удалось оформить заказ: " + e.getMessage());
        }
    }

    private void handleShowClients(long chatId, User user) {
        List<Client> clients = botDialogService.getOrCreateDemoClients(user);
        StringBuilder sb = new StringBuilder("👥 *Твои клиенты и условия:*\n\n");
        for (Client c : clients) {
            String pay = "CASHLESS".equalsIgnoreCase(c.getPaymentType()) ? "Безнал (/0.9)" : "Наличные";
            sb.append("• *").append(c.getLegalName()).append("*\n")
                    .append("   📍 ").append(c.getAddress()).append("\n")
                    .append("   💳 Колонка: `").append(c.getDefaultPriceType())
                    .append("` | Скидка: `").append(c.getDiscountPercent()).append("%` | ")
                    .append(pay).append("\n\n");
        }
        sendMarkdown(chatId, sb.toString());
    }

    private void handleStartOrder(long chatId, User user) {
        List<Client> clients = botDialogService.getOrCreateDemoClients(user);
        InlineKeyboardMarkup.InlineKeyboardMarkupBuilder kb = InlineKeyboardMarkup.builder();
        for (Client c : clients) {
            kb.keyboardRow(new InlineKeyboardRow(
                    InlineKeyboardButton.builder()
                            .text("🏢 " + c.getLegalName())
                            .callbackData("SELECT_CLIENT:" + c.getId())
                            .build()
            ));
        }
        sendMarkdownWithKeyboard(chatId, "🛒 *Оформление нового заказа*\n\nШаг 1: Выбери клиента (точку доставки):", kb.build());
    }

    private User getOrCreateUser(Long telegramId, String username, String fullName) {
        return userRepository.findByTelegramId(telegramId).orElseGet(() -> {
            boolean isFirstUser = userRepository.count() == 0;
            return userRepository.save(User.builder()
                    .telegramId(telegramId)
                    .username(username)
                    .fullName(fullName.isBlank() ? "Сотрудник #" + telegramId : fullName)
                    .role(isFirstUser ? "ADMIN" : "MANAGER")
                    .isApproved(isFirstUser)
                    .createdAt(LocalDateTime.now())
                    .build());
        });
    }

    private void handleExcelUpload(long chatId, Document doc) {
        String fileName = doc.getFileName();
        if (fileName == null || !fileName.toLowerCase().endsWith(".xlsx")) {
            sendText(chatId, "⚠️ Пожалуйста, отправь прайс в формате .xlsx");
            return;
        }
        try {
            sendText(chatId, "⏳ Загружаю и разбираю прайс: " + fileName + "...");
            File tgFile = telegramClient.execute(new GetFile(doc.getFileId()));
            try (InputStream is = telegramClient.downloadFileAsStream(tgFile)) {
                var summary = priceImportService.importExcel(is, fileName);
                sendText(chatId, "✅ Прайс успешно обновлён!\n"
                        + "• Линия: " + summary.lineName() + "\n"
                        + "• Колонка цен: " + summary.priceType() + "\n"
                        + "• Категорий: " + summary.categoriesCount() + "\n"
                        + "• Активных товаров: " + summary.productsCount());
            }
        } catch (Exception e) {
            log.error("Ошибка загрузки Excel из Telegram", e);
            sendText(chatId, "❌ Ошибка разбора файла: " + e.getMessage());
        }
    }

    private void sendMainMenu(long chatId, User user) {
        ReplyKeyboardMarkup persistentMenu = ReplyKeyboardMarkup.builder()
                .keyboardRow(new KeyboardRow("🏠 Главное меню"))
                .resizeKeyboard(true)
                .build();

        try {
            telegramClient.execute(SendMessage.builder()
                    .chatId(chatId)
                    .text("👋 Привет, *" + user.getFullName() + "*! (Роль: `" + user.getRole() + "`)")
                    .parseMode("Markdown")
                    .replyMarkup(persistentMenu)
                    .build());
        } catch (Exception ignored) {}

        InlineKeyboardMarkup keyboard = InlineKeyboardMarkup.builder()
                .keyboardRow(new InlineKeyboardRow(
                        InlineKeyboardButton.builder().text("🛒 Новый заказ").callbackData("NEW_ORDER").build()
                ))
                .keyboardRow(new InlineKeyboardRow(
                        InlineKeyboardButton.builder().text("📦 Остатки и прайс").callbackData("CATALOG").build(),
                        InlineKeyboardButton.builder().text("👥 Мои клиенты").callbackData("CLIENTS").build()
                ))
                .build();

        sendMarkdownWithKeyboard(chatId,
                "Выбери действие ниже или просто напиши вкус для быстрого поиска остатков:",
                keyboard);
    }

    private void sendMarkdown(long chatId, String text) {
        try {
            telegramClient.execute(SendMessage.builder()
                    .chatId(chatId)
                    .text(text)
                    .parseMode("Markdown")
                    .build());
        } catch (Exception e) {
            log.error("Ошибка отправки Markdown сообщения", e);
            sendText(chatId, text);
        }
    }

    private void sendMarkdownWithKeyboard(long chatId, String text, InlineKeyboardMarkup keyboard) {
        try {
            telegramClient.execute(SendMessage.builder()
                    .chatId(chatId)
                    .text(text)
                    .parseMode("Markdown")
                    .replyMarkup(keyboard)
                    .build());
        } catch (Exception e) {
            log.error("Ошибка отправки клавиатуры", e);
        }
    }
    private void sendText(long chatId, String text) {
        try {
            telegramClient.execute(SendMessage.builder().chatId(chatId).text(text).build());
        } catch (Exception e) {
            log.error("Ошибка отправки сообщения", e);
        }
    }
}