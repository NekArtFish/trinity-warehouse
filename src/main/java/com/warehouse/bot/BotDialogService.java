package com.warehouse.bot;

import com.warehouse.domain.entity.*;
import com.warehouse.repository.*;
import com.warehouse.service.importer.PlonqExcelPriceParser;
import com.warehouse.service.order.OrderDraftService;
import com.warehouse.service.order.OrderExcelExporter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BotDialogService {

    private final LineRepository lineRepository;
    private final ProductRepository productRepository;
    private final ProductPriceRepository productPriceRepository;
    private final ClientRepository clientRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderDraftService orderDraftService;
    private final OrderExcelExporter orderExcelExporter;

    public record ExportedOrderFile(String fileName, byte[] content, String caption) {}

    @Transactional(readOnly = true)
    public String searchStockByQuery(String rawQuery) {
        String normalized = PlonqExcelPriceParser.normalizeForSearch(rawQuery);
        if (normalized.length() < 2) {
            return "⚠️ Введи минимум 2 буквы для поиска товара (например: `арбуз` или `ананас`).";
        }

        List<Line> lines = lineRepository.findAll();
        StringBuilder sb = new StringBuilder("🔍 *Результаты поиска:* `").append(rawQuery).append("`\n\n");
        boolean foundAny = false;

        for (Line line : lines) {
            List<Product> products = productRepository
                    .findTop15ByLineAndIsActiveTrueAndNormalizedNameContaining(line, normalized);
            if (!products.isEmpty()) {
                foundAny = true;
                sb.append("🏭 *").append(line.getName()).append(":*\n");
                for (Product p : products) {
                    String pricesStr = productPriceRepository.findAllByProduct(p).stream()
                            .map(pp -> pp.getPriceType() + ": " + pp.getPrice() + "₽")
                            .collect(Collectors.joining(" | "));
                    sb.append("• ").append(p.getRawName())
                            .append("\n   📦 Остаток: *").append(p.getStockQty()).append(" шт.*")
                            .append(" | 💰 ").append(pricesStr.isEmpty() ? "нет цены" : pricesStr)
                            .append("\n");
                }
                sb.append("\n");
            }
        }

        if (!foundAny) {
            return "😔 По запросу `" + rawQuery + "` ничего не найдено в активных остатках.";
        }
        return sb.toString();
    }
    @Transactional
    public List<Client> getOrCreateDemoClients(User manager) {
        List<Client> existing = clientRepository.findAllByManagerOrderByLegalNameAsc(manager);
        if (!existing.isEmpty()) {
            return existing;
        }
        Line line1 = lineRepository.findByCode("LINE_1").orElseThrow();
        Line line2 = lineRepository.findByCode("LINE_2").orElseThrow();

        clientRepository.save(Client.builder()
                .manager(manager)
                .legalName("ООО Вейп Шоп Питер (Безнал 5%)")
                .address("Санкт-Петербург, Невский пр., д. 100")
                .defaultLine(line2)
                .defaultPriceType("SR")
                .discountPercent(new BigDecimal("5.00"))
                .paymentType("CASHLESS")
                .createdAt(LocalDateTime.now())
                .build());

        clientRepository.save(Client.builder()
                .manager(manager)
                .legalName("ИП Иванов А.А. (Нал, без скидки)")
                .address("Санкт-Петербург, Лиговский пр., д. 50")
                .defaultLine(line1)
                .defaultPriceType("S")
                .discountPercent(BigDecimal.ZERO)
                .paymentType("CASH")
                .createdAt(LocalDateTime.now())
                .build());

        return clientRepository.findAllByManagerOrderByLegalNameAsc(manager);
    }

    @Transactional
    public String startNewDraftOrderMessage(User manager, Long clientId) {
        Client client = clientRepository.findById(clientId)
                .orElseThrow(() -> new IllegalArgumentException("Клиент не найден"));
        Order draft = orderDraftService.getOrCreateDraft(manager, client, client.getDefaultLine());
        return "📝 *Черновик заказа №" + draft.getId() + " открыт!*\n"
                + "• Клиент: *" + client.getLegalName() + "*\n"
                + "• Линия отгрузки: *" + draft.getLine().getName() + "*\n\n"
                + "Теперь пиши в чат *название вкуса и количество через пробел*.\n"
                + "Например: `арбуз 10`";
    }

    @Transactional(readOnly = true)
    public Optional<Order> findActiveDraft(User manager) {
        return orderRepository.findFirstByManagerAndStatusOrderByCreatedAtDesc(manager, "DRAFT");
    }

    @Transactional
    public String addItemToActiveDraft(User manager, String query, int qty) {
        Order draft = orderRepository.findFirstByManagerAndStatusOrderByCreatedAtDesc(manager, "DRAFT")
                .orElseThrow(() -> new IllegalStateException("Нет активного черновика заказа"));

        String normalized = PlonqExcelPriceParser.normalizeForSearch(query);
        List<Product> found = productRepository
                .findTop15ByLineAndIsActiveTrueAndNormalizedNameContaining(draft.getLine(), normalized);

        if (found.isEmpty()) {
            return "😔 На линии *" + draft.getLine().getName() + "* ничего не найдено по запросу `" + query + "`.";
        }
        Product product = found.get(0);
        orderDraftService.addOrUpdateItem(draft, product, qty);

        List<OrderItem> items = orderItemRepository.findAllByOrder(draft);
        StringBuilder sb = new StringBuilder("✅ Добавлено: *").append(product.getRawName())
                .append("* — `").append(qty).append(" шт.`\n\n")
                .append("🛒 *Текущая корзина (Заказ №").append(draft.getId()).append("):*\n");
        for (OrderItem item : items) {
            BigDecimal lineTotal = item.getPriceAtOrder().multiply(BigDecimal.valueOf(item.getQuantity()));
            sb.append("• ").append(item.getProduct().getRawName())
                    .append(" — `").append(item.getQuantity()).append(" шт.` × `")
                    .append(item.getPriceAtOrder()).append("₽` = *").append(lineTotal).append("₽*\n");
        }
        sb.append("\n💰 *Итого по заказу:* `").append(draft.getTotalAmount()).append(" руб.`");
        return sb.toString();
    }

    @Transactional
    public ExportedOrderFile submitActiveDraftAndExport(User manager) {
        Order draft = orderRepository.findFirstByManagerAndStatusOrderByCreatedAtDesc(manager, "DRAFT")
                .orElseThrow(() -> new IllegalStateException("Нет активного черновика заказа"));

        Order submitted = orderDraftService.submitOrder(draft, "Оформлено через Telegram-бот");
        List<OrderItem> items = orderItemRepository.findAllByOrder(submitted);
        byte[] excelBytes = orderExcelExporter.exportOrderToExcel(submitted, items);

        String caption = "✅ *Заказ №" + submitted.getId() + " успешно оформлен!*\n"
                + "• Клиент: " + submitted.getClient().getLegalName() + "\n"
                + "• Линия: " + submitted.getLine().getName() + "\n"
                + "• Позиций: " + items.size() + "\n"
                + "• Итоговая сумма: *" + submitted.getTotalAmount() + " руб.*\n\n"
                + "📎 Готовый бланк для операторов 1С во вложении:";

        return new ExportedOrderFile("Заказ_" + submitted.getId() + ".xlsx", excelBytes, caption);
    }
}
