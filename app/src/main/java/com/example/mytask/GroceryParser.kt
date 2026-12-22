package com.example.mytask



data class GroceryItem(
    val name: String,
    val quantity: String = ""
)

object GroceryParser {

    private val groceries = listOf(
        "coconut oil",
        "olive oil",
        "sunflower oil",
        "red rice",
        "boiled rice",
        "brown rice",
        "basmati rice",
        "white rice",
        "sweet potatoes",
        "potatoes",
        "tomatoes",
        "onions",
        "green chillies",
        "curry leaves",
        "coriander leaves",
        "ginger garlic paste",
        "ginger",
        "garlic",
        "milk powder",
        "wheat flour",
        "rice flour",
        "toor dal",
        "moong dal",
        "urad dal",
        "chickpeas",
        "sweet potato",
        "broccoli",
        "mushroom",
        "mushrooms",
        "water",
        "bread",
        "butter",
        "cheese",
        "eggs",
        "milk",
        "curd",
        "yogurt",
        "sugar",
        "salt",
        "atta",
        "dal",
        "apples",
        "bananas",
        "oranges",
        "carrots",
        "beans",
        "cabbage",
        "cauliflower",
        "spinach",
        "coconut",
        "peanuts",
        "coffee",
        "tea",
        "biscuits"
    ).sortedByDescending { it.length }

    fun parse(sentence: String): List<GroceryItem> {
        var text = sentence.lowercase()
            .replace(
                Regex(
                    "^(please\\s+)?(i need|i want|buy|get|add|please get)\\s+"
                ),
                ""
            )
            .replace(Regex("[,.!?]"), " ")
            .replace(Regex("\\s+and\\s+"), " ")
            .trim()

        val found = mutableListOf<GroceryItem>()

        while (text.isNotBlank()) {
            val match = groceries.firstOrNull { item ->
                Regex(
                    "(^|\\s)${Regex.escape(item)}($|\\s)"
                ).containsMatchIn(text)
            }

            if (match == null) break

            val regex = Regex(
                "(^|\\s)${Regex.escape(match)}($|\\s)"
            )
            val result = regex.find(text) ?: break

            val before = text.substring(0, result.range.first)
            val after = text.substring(result.range.last + 1)

            val quantityMatch = Regex(
                "(\\d+(?:\\.\\d+)?\\s*(?:kg|kilos?|grams?|g|litres?|liters?|l|ml|packets?|packs?|pieces?|dozen))\\s*$"
            ).find(before)

            val quantity = quantityMatch?.value?.trim().orEmpty()

            found.add(
                GroceryItem(
                    name = match,
                    quantity = quantity
                )
            )

            val remainingBefore = if (quantity.isNotEmpty()) {
                before.removeSuffix(quantity).trim()
            } else {
                before.trim()
            }

            text = "$remainingBefore $after".trim()
        }

        return found.distinctBy { it.name }
    }
}
