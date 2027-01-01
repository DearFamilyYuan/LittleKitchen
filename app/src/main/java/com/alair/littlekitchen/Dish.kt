package com.alair.littlekitchen

/**
 * Data model for the 15 dishes and their fixed cook steps.
 *
 * The flow per dish (adapted automatically, no settings):
 *   SELECT -> WASH -> CUT -> [CRACK if eggs] -> ADD -> STIR -> PLATE -> SERVE
 * Steps with an empty task list are skipped (e.g. cookies: no wash, no cut).
 *
 * Same idea as FoodRenderer's constants in the sibling projects: plain
 * data here, all drawing lives in the Renderers / GameView.
 */
object Dish {

    /** Cut-piece shapes drawn in the stack area after each cut. */
    enum class Piece { ROUNDS, CHUNKS, STRIPS, TEAR }

    /** Which wobble the pot uses during the stir step. */
    enum class Stir { FRY, SOUP, MIX, KNEAD, BOIL }

    /** The serving vessel shown in the plate step. */
    enum class Plate { DISH, SOUP_BOWL, GLASS_BOWL, BAKE_TRAY, NOODLE_BOWL }

    /** One washable item: ingredient id + number of mud spots. */
    class WashTask(val ingredient: Int, val spots: Int)

    /** One cuttable item: ingredient id + cut lines + piece shape. */
    class CutTask(val ingredient: Int, val lines: Int, val piece: Piece,
                  val tear: Boolean = false)

    class Definition(
        val id: Int,
        val nameRes: Int,
        val selectVoice: Int,
        val wash: List<WashTask>,
        val cut: List<CutTask>,
        val eggs: Int,
        val add: List<Int>,        // ingredient ids, in the order they go in
        val stir: Stir,
        val plate: Plate
    )

    val all: List<Definition> = listOf(
        Definition(
            id = 0,
            nameRes = R.string.dish_tomato_egg,
            selectVoice = R.raw.select_tomato_egg,
            wash = listOf(WashTask(FoodRenderer.TOMATO, 3)),
            cut = listOf(CutTask(FoodRenderer.TOMATO, 2, Piece.CHUNKS)),
            eggs = 2,
            add = listOf(FoodRenderer.TOMATO, FoodRenderer.EGG, FoodRenderer.SCALLION),
            stir = Stir.FRY,
            plate = Plate.DISH
        ),
        Definition(
            id = 1,
            nameRes = R.string.dish_veg_soup,
            selectVoice = R.raw.select_veg_soup,
            wash = listOf(
                WashTask(FoodRenderer.CARROT, 3),
                WashTask(FoodRenderer.POTATO, 3),
                WashTask(FoodRenderer.GREENS, 2)
            ),
            cut = listOf(
                CutTask(FoodRenderer.CARROT, 2, Piece.ROUNDS),
                CutTask(FoodRenderer.POTATO, 3, Piece.STRIPS),
                CutTask(FoodRenderer.GREENS, 1, Piece.TEAR, tear = true)
            ),
            eggs = 0,
            add = listOf(FoodRenderer.CARROT, FoodRenderer.POTATO, FoodRenderer.GREENS),
            stir = Stir.SOUP,
            plate = Plate.SOUP_BOWL
        ),
        Definition(
            id = 2,
            nameRes = R.string.dish_fruit_salad,
            selectVoice = R.raw.select_fruit_salad,
            wash = listOf(
                WashTask(FoodRenderer.APPLE, 3),
                WashTask(FoodRenderer.STRAWBERRY, 2)
            ),
            cut = listOf(
                CutTask(FoodRenderer.APPLE, 2, Piece.CHUNKS),
                CutTask(FoodRenderer.BANANA, 2, Piece.ROUNDS)
            ),
            eggs = 0,
            add = listOf(FoodRenderer.APPLE, FoodRenderer.BANANA, FoodRenderer.STRAWBERRY),
            stir = Stir.MIX,
            plate = Plate.GLASS_BOWL
        ),
        Definition(
            id = 3,
            nameRes = R.string.dish_cookies,
            selectVoice = R.raw.select_cookies,
            wash = emptyList(),
            cut = emptyList(),
            eggs = 1,
            add = listOf(FoodRenderer.FLOUR, FoodRenderer.SUGAR, FoodRenderer.EGG),
            stir = Stir.KNEAD,
            plate = Plate.BAKE_TRAY
        ),
        Definition(
            id = 4,
            nameRes = R.string.dish_noodles,
            selectVoice = R.raw.select_noodles,
            wash = listOf(WashTask(FoodRenderer.GREENS, 2)),
            cut = listOf(CutTask(FoodRenderer.GREENS, 1, Piece.TEAR, tear = true)),
            eggs = 1,
            add = listOf(FoodRenderer.NOODLES, FoodRenderer.GREENS, FoodRenderer.EGG),
            stir = Stir.BOIL,
            plate = Plate.NOODLE_BOWL
        ),
        Definition(
            id = 5,
            nameRes = R.string.dish_tomato_soup,
            selectVoice = R.raw.select_tomato_soup,
            wash = listOf(WashTask(FoodRenderer.TOMATO, 3)),
            cut = listOf(CutTask(FoodRenderer.TOMATO, 2, Piece.CHUNKS)),
            eggs = 1,
            add = listOf(FoodRenderer.TOMATO, FoodRenderer.EGG, FoodRenderer.SCALLION),
            stir = Stir.SOUP,
            plate = Plate.SOUP_BOWL
        ),
        Definition(
            id = 6,
            nameRes = R.string.dish_carrot_egg,
            selectVoice = R.raw.select_carrot_egg,
            wash = listOf(WashTask(FoodRenderer.CARROT, 3)),
            cut = listOf(CutTask(FoodRenderer.CARROT, 2, Piece.ROUNDS)),
            eggs = 2,
            add = listOf(FoodRenderer.CARROT, FoodRenderer.EGG, FoodRenderer.SCALLION),
            stir = Stir.FRY,
            plate = Plate.DISH
        ),
        Definition(
            id = 7,
            nameRes = R.string.dish_egg_pancake,
            selectVoice = R.raw.select_egg_pancake,
            wash = emptyList(),
            cut = emptyList(),
            eggs = 2,
            add = listOf(FoodRenderer.FLOUR, FoodRenderer.EGG, FoodRenderer.SCALLION),
            stir = Stir.KNEAD,
            plate = Plate.BAKE_TRAY
        ),
        Definition(
            id = 8,
            nameRes = R.string.dish_potato_pancake,
            selectVoice = R.raw.select_potato_pancake,
            wash = listOf(WashTask(FoodRenderer.POTATO, 3)),
            cut = listOf(CutTask(FoodRenderer.POTATO, 3, Piece.STRIPS)),
            eggs = 1,
            add = listOf(FoodRenderer.POTATO, FoodRenderer.FLOUR, FoodRenderer.EGG),
            stir = Stir.KNEAD,
            plate = Plate.BAKE_TRAY
        ),
        Definition(
            id = 9,
            nameRes = R.string.dish_banana_pancake,
            selectVoice = R.raw.select_banana_pancake,
            wash = emptyList(),
            cut = listOf(CutTask(FoodRenderer.BANANA, 2, Piece.ROUNDS)),
            eggs = 1,
            add = listOf(FoodRenderer.BANANA, FoodRenderer.FLOUR, FoodRenderer.EGG),
            stir = Stir.KNEAD,
            plate = Plate.BAKE_TRAY
        ),
        Definition(
            id = 10,
            nameRes = R.string.dish_strawberry_cookie,
            selectVoice = R.raw.select_strawberry_cookie,
            wash = listOf(WashTask(FoodRenderer.STRAWBERRY, 2)),
            cut = emptyList(),
            eggs = 0,
            add = listOf(FoodRenderer.STRAWBERRY, FoodRenderer.FLOUR, FoodRenderer.SUGAR),
            stir = Stir.KNEAD,
            plate = Plate.BAKE_TRAY
        ),
        Definition(
            id = 11,
            nameRes = R.string.dish_veg_salad,
            selectVoice = R.raw.select_veg_salad,
            wash = listOf(
                WashTask(FoodRenderer.GREENS, 2),
                WashTask(FoodRenderer.CARROT, 3),
                WashTask(FoodRenderer.TOMATO, 3)
            ),
            cut = listOf(
                CutTask(FoodRenderer.GREENS, 1, Piece.TEAR, tear = true),
                CutTask(FoodRenderer.CARROT, 2, Piece.ROUNDS),
                CutTask(FoodRenderer.TOMATO, 2, Piece.CHUNKS)
            ),
            eggs = 0,
            add = listOf(FoodRenderer.GREENS, FoodRenderer.CARROT, FoodRenderer.TOMATO),
            stir = Stir.MIX,
            plate = Plate.GLASS_BOWL
        ),
        Definition(
            id = 12,
            nameRes = R.string.dish_egg_noodles,
            selectVoice = R.raw.select_egg_noodles,
            wash = listOf(WashTask(FoodRenderer.GREENS, 2)),
            cut = listOf(CutTask(FoodRenderer.GREENS, 1, Piece.TEAR, tear = true)),
            eggs = 1,
            add = listOf(FoodRenderer.NOODLES, FoodRenderer.EGG, FoodRenderer.GREENS),
            stir = Stir.BOIL,
            plate = Plate.NOODLE_BOWL
        ),
        Definition(
            id = 13,
            nameRes = R.string.dish_tomato_noodles,
            selectVoice = R.raw.select_tomato_noodles,
            wash = listOf(WashTask(FoodRenderer.TOMATO, 3)),
            cut = listOf(CutTask(FoodRenderer.TOMATO, 2, Piece.CHUNKS)),
            eggs = 0,
            add = listOf(FoodRenderer.NOODLES, FoodRenderer.TOMATO, FoodRenderer.SCALLION),
            stir = Stir.BOIL,
            plate = Plate.NOODLE_BOWL
        ),
        Definition(
            id = 14,
            nameRes = R.string.dish_fruit_soup,
            selectVoice = R.raw.select_fruit_soup,
            wash = listOf(
                WashTask(FoodRenderer.APPLE, 3),
                WashTask(FoodRenderer.STRAWBERRY, 2)
            ),
            cut = listOf(CutTask(FoodRenderer.APPLE, 2, Piece.CHUNKS)),
            eggs = 0,
            add = listOf(FoodRenderer.APPLE, FoodRenderer.BANANA, FoodRenderer.SUGAR),
            stir = Stir.SOUP,
            plate = Plate.SOUP_BOWL
        )
    )
}
