package de.hko.kochbuch

import de.hko.kochbuch.domain.UnitConverter
import org.junit.Assert.assertEquals
import org.junit.Test

class UnitConverterTest {
    private fun ing(s: String) = UnitConverter.convertIngredient(s)
    private fun txt(s: String) = UnitConverter.convertText(s)

    @Test fun flourCupsBecomeGrams() = assertEquals("250 g all-purpose flour", ing("2 cups all-purpose flour"))
    @Test fun sugarHalfCup() = assertEquals("100 g sugar", ing("1/2 cup sugar"))
    @Test fun milkCupsBecomeMl() = assertEquals("240 ml milk", ing("1 cup milk"))
    @Test fun cupOf() = assertEquals("240 ml water", ing("1 cup of water"))
    @Test fun ounces() = assertEquals("225 g cream cheese", ing("8 oz cream cheese"))
    @Test fun gluedOunces() = assertEquals("225 g cream cheese", ing("8oz cream cheese"))
    @Test fun pounds() = assertEquals("1,02 kg ground beef", ing("2 1/4 lbs ground beef"))
    @Test fun poundSimple() = assertEquals("455 g ground beef", ing("1 lb ground beef"))
    @Test fun fluidOunces() = assertEquals("120 ml cream", ing("4 fl oz cream"))
    @Test fun stickButter() = assertEquals("115 g butter", ing("1 stick butter"))
    @Test fun spoonsStay() = assertEquals("2 tbsp olive oil", ing("2 tbsp olive oil"))
    @Test fun metricUntouched() = assertEquals("200 g Mehl", ing("200 g Mehl"))
    @Test fun canInBrackets() = assertEquals("1 (395 g) can tomatoes", ing("1 (14 oz) can tomatoes"))
    @Test fun range() = assertEquals("480–720 ml broth", ing("2-3 cups broth"))

    @Test fun oven() = assertEquals("Preheat oven to 180 °C.", txt("Preheat oven to 350°F."))
    @Test fun ovenWords() = assertEquals("Bake at 200 °C", txt("Bake at 400 degrees F"))
    @Test fun ovenRange() = assertEquals("at 180–190 °C", txt("at 350-375°F"))
    @Test fun pan() = assertEquals("a 23 × 33 cm pan", txt("a 9x13-inch pan"))
    @Test fun inchPieces() = assertEquals("cut into 2,5 cm pieces", txt("cut into 1-inch pieces"))
    @Test fun germanTextUntouched() = assertEquals("Bei 180 °C backen.", txt("Bei 180 °C backen."))
    @Test fun inWordNotTouched() = assertEquals("Stir in the flour", txt("Stir in the flour"))

    @Test fun spoonsGerman() = assertEquals("1 TL garam masala", UnitConverter.convertIngredient("1 teaspoon garam masala", "de"))
    @Test fun tablespoonsGerman() = assertEquals("3 EL oil (or ghee)", UnitConverter.convertIngredient("3 tablespoons oil ((or ghee))", "de"))
    @Test fun spoonRangeWithTo() = assertEquals(
        "½–1 TL chili powder (use 1 ½ TL for extra heat)",
        UnitConverter.convertIngredient("½ to 1 teaspoon chili powder ((use 1 ½ teaspoons for extra heat))", "de"),
    )
    @Test fun spoonsEnglishShort() = assertEquals("1 tbsp lemon juice", UnitConverter.convertIngredient("1 tablespoon lemon juice", "en"))
    @Test fun metricInBracketsWins() = assertEquals("700 g chicken boneless", ing("1 1/2 lbs (700 grams) chicken boneless"))
    @Test fun metricInBracketsCup() = assertEquals("180 g onions", ing("1 1/2 cups (180 grams) onions"))
    @Test fun spoonInText() = assertEquals("or ¾ EL grated ginger", UnitConverter.convertText("or ¾ tbsp grated ginger", "de"))
}
