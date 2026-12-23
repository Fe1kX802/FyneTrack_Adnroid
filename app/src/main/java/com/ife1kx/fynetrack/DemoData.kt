package com.ife1kx.fynetrack

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class DemoDataSet(
    val categories: List<ExpenseCategory>,
    val expected: List<Expense>,
    val actual: List<Expense>
)

data class DemoDataSeedResult(
    val expectedAdded: Int,
    val actualAdded: Int,
    val categoriesAdded: Int
)

data class DemoDataRemovalResult(
    val expectedRemoved: Int,
    val actualRemoved: Int,
    val categoriesRemoved: Int
)

object DemoDataFactory {
    const val ID_PREFIX = "fynetrack-demo-"

    private data class Template(
        val key: String,
        val title: String,
        val category: ExpenseCategory,
        val importance: Int,
        val dueDay: Int,
        val expectedByMonth: List<Long>,
        val actualByMonth: List<Long>
    )

    private val templates = listOf(
        Template("housing", "Аренда квартиры", ExpenseCategory("demo_housing", "Жильё", "home"), 3, 3,
            listOf(4_500_000L, 4_500_000L, 4_550_000L), listOf(4_500_000L, 4_500_000L, 4_550_000L)),
        Template("utilities", "Коммунальные услуги", ExpenseCategory("demo_utilities", "Коммунальные", "bolt"), 3, 5,
            listOf(720_000L, 710_000L, 690_000L), listOf(795_000L, 760_000L, 680_000L)),
        Template("communications", "Интернет и мобильная связь", ExpenseCategory("demo_communications", "Связь", "wifi"), 3, 8,
            listOf(70_000L, 70_000L, 70_000L), listOf(65_000L, 72_000L, 69_000L)),
        Template("groceries", "Продукты", ExpenseCategory("demo_food", "Продукты", "shopping-bag"), 3, 11,
            listOf(1_800_000L, 1_750_000L, 1_850_000L), listOf(1_690_000L, 1_940_000L, 1_750_000L)),
        Template("transport", "Транспорт", ExpenseCategory("demo_transport", "Транспорт", "directions-transit"), 2, 15,
            listOf(400_000L, 400_000L, 410_000L), listOf(465_000L, 385_000L, 440_000L)),
        Template("cafe", "Кафе и доставка", ExpenseCategory("demo_cafe", "Кафе", "restaurant"), 1, 18,
            listOf(350_000L, 350_000L, 360_000L), listOf(420_000L, 310_000L, 460_000L)),
        Template("health", "Аптека и бытовые товары", ExpenseCategory("demo_health", "Здоровье", "medical-services"), 2, 21,
            listOf(250_000L, 250_000L, 250_000L), listOf(160_000L, 290_000L, 220_000L)),
        Template("subscriptions", "Подписки", ExpenseCategory.SUBSCRIPTIONS, 1, 25,
            listOf(150_000L, 150_000L, 150_000L), listOf(150_000L, 150_000L, 150_000L))
    )

    private val unplannedAmounts = listOf(180_000L, 240_000L, 95_000L)

    fun create(today: LocalDate = LocalDate.now()): DemoDataSet {
        val currentMonth = YearMonth.from(today)
        val expected = mutableListOf<Expense>()
        val actual = mutableListOf<Expense>()

        for (monthsAgo in 0..2) {
            val month = currentMonth.minusMonths(monthsAgo.toLong())
            for (template in templates) {
                val date = month.atDay(template.dueDay.coerceAtMost(month.lengthOfMonth()))
                expected += Expense(
                    id = "${ID_PREFIX}${month}-expected-${template.key}",
                    title = template.title,
                    amountCents = template.expectedByMonth[monthsAgo],
                    nextPaymentDate = date,
                    importance = template.importance,
                    category = template.category,
                    createdAt = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                )

                if (month != currentMonth || !date.isAfter(today)) {
                    actual += Expense(
                        id = "${ID_PREFIX}${month}-actual-${template.key}",
                        title = template.title,
                        amountCents = template.actualByMonth[monthsAgo],
                        nextPaymentDate = date,
                        importance = template.importance,
                        category = template.category,
                        createdAt = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    )
                }
            }

            val unplannedDate = month.atDay(22.coerceAtMost(month.lengthOfMonth()))
            if (month != currentMonth || !unplannedDate.isAfter(today)) {
                actual += Expense(
                    id = "${ID_PREFIX}${month}-actual-unplanned",
                    title = "Незапланированная покупка для дома",
                    amountCents = unplannedAmounts[monthsAgo],
                    nextPaymentDate = unplannedDate,
                    importance = 1,
                    category = ExpenseCategory.OTHER,
                    createdAt = unplannedDate.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                )
            }
        }

        val categories = (templates.map { it.category } + ExpenseCategory.OTHER)
            .distinctBy { it.id }
        return DemoDataSet(categories, expected, actual)
    }

    fun mergeMissing(existing: List<Expense>, candidates: List<Expense>): List<Expense> {
        val existingIds = existing.mapTo(HashSet()) { it.id }
        return existing + candidates.filterNot { it.id in existingIds }
    }

    fun removeGenerated(rows: List<Expense>): List<Expense> =
        rows.filterNot { it.id.startsWith(ID_PREFIX) }
}
