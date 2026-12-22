package com.warehouse;

import com.warehouse.domain.entity.*;
import com.warehouse.repository.*;
import com.warehouse.service.order.OrderDraftService;
import com.warehouse.service.order.OrderExcelExporter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.Commit;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class OrderFlowIntegrationTest {

    @Autowired private UserRepository userRepository;
    @Autowired private ClientRepository clientRepository;
    @Autowired private LineRepository lineRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private OrderItemRepository orderItemRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;
    @Autowired private OrderDraftService orderDraftService;
    @Autowired private OrderExcelExporter orderExcelExporter;

    @Test
    @Transactional
    @Commit
    void shouldCreateOrderCalculateCashlessAndExportExcel() throws Exception {
        // 1. Находим или создаём торгового (Роман Сусарин)
        User manager = userRepository.findByTelegramId(100200300L)
                .orElseGet(() -> userRepository.save(User.builder()
                        .telegramId(100200300L)
                        .username("rsusarin")
                        .fullName("Сусарин Роман")
                        .managerCode("МН-01")
                        .role("MANAGER")
                        .isApproved(true)
                        .createdAt(LocalDateTime.now())
                        .build()));

        // 2. Берём 2-ю линию РЕ (она уже загружена в базу прошлым тестом!)
        Line line2 = lineRepository.findByCode("LINE_2").orElseThrow();

        // 3. Создаём клиента с индивидуальной скидкой 5% и формой оплаты БЕЗНАЛ (/ 0.9)
        Client client = clientRepository.save(Client.builder()
                .manager(manager)
                .legalName("ООО Вейп Шоф Питер")
                .address("Санкт-Петербург, Невский пр., д. 100")
                .defaultLine(line2)
                .defaultPriceType("SR")
                .discountPercent(new BigDecimal("5.00"))
                .paymentType("CASHLESS")
                .createdAt(LocalDateTime.now())
                .build());

        // 4. Открываем черновик (DRAFT) и добавляем два товара из базы
        Order draft = orderDraftService.getOrCreateDraft(manager, client, line2);

        List<Product> products = productRepository
                .findTop15ByLineAndIsActiveTrueAndNormalizedNameContaining(line2, "plonq");
        assertThat(products).hasSizeGreaterThanOrEqualTo(2);

        draft = orderDraftService.addOrUpdateItem(draft, products.get(0), 10);
        draft = orderDraftService.addOrUpdateItem(draft, products.get(1), 5);

        // 5. Оформляем заказ (переводим в SUBMITTED + создаём задачу в Outbox)
        Order submitted = orderDraftService.submitOrder(draft, "Доставка строго до 15:00, код домофона 45К");

        // 6. Генерируем итоговый .xlsx файл и сохраняем его в src/test/resources/prices для проверки глазами
        List<OrderItem> items = orderItemRepository.findAllByOrderOrderByIdAsc(submitted);
        byte[] excelBytes = orderExcelExporter.exportOrderToExcel(submitted, items);

        Path outFile = Paths.get("src/test/resources/prices/Заказ_" + submitted.getId() + ".xlsx");
        Files.write(outFile, excelBytes);

        System.out.println("✅ ЗАКАЗ №" + submitted.getId() + " ОФОРМЛЕН!");
        System.out.println("   - Клиент: " + client.getLegalName() + " (скидка 5%, Безнал /0.9)");
        System.out.println("   - Позиций в заказе: " + items.size());
        System.out.println("   - Итоговая сумма: " + submitted.getTotalAmount() + " руб.");
        System.out.println("   - Задач в Outbox для Telegram: " + outboxEventRepository.count());
        System.out.println("   - Файл накладной сохранён: " + outFile.toAbsolutePath());

        assertThat(submitted.getStatus()).isEqualTo("SUBMITTED");
        assertThat(submitted.getTotalAmount()).isGreaterThan(BigDecimal.ZERO);
        assertThat(outboxEventRepository.count()).isGreaterThan(0);
    }
}
