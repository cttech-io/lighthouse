package io.cttech.lighthouse.library

import org.junit.Assert.assertEquals
import org.junit.Test

class TitleCleanerTest {
    private fun check(file: String, expected: String) = assertEquals(expected, TitleCleaner.clean(file))

    @Test fun noIntroWithRegionsAndTrailingArticle() =
        check("Simpsons, The - Hit & Run (Europe, Australia) (En,Fr,De,Es).iso", "The Simpsons: Hit & Run")

    @Test fun versionTag() = check("Grand Theft Auto - San Andreas (USA) (v3.00).iso", "Grand Theft Auto: San Andreas")

    @Test fun squareBracketTags() = check("Pokemon - Yellow Version (UE) [C][!].gbc", "Pokemon: Yellow Version")

    @Test fun underscoreStandsInForColon() = check("Halo_ The Master Chief Collection.steam", "Halo: The Master Chief Collection")

    @Test fun dashStandsInForColon() =
        check("The Legend of Zelda- Link's Awakening [01006BB00C6F0000][v131072].nup", "The Legend of Zelda: Link's Awakening")

    @Test fun hyphenatedWordsStay() = check("Spider-Man - Web of Shadows (USA).iso", "Spider-Man: Web of Shadows")

    @Test fun trademarkStripped() = check("Life is Strange™.steam", "Life is Strange")

    @Test fun copyNumberAfterTheTags() = check("Pokemon - Silver Version (UE) [C][!] 1.zip", "Pokemon: Silver Version")

    @Test fun sequelNumbersStay() {
        check("Tekken 3 (USA).chd", "Tekken 3")
        check("Tekken 3.chd", "Tekken 3")
        check("Gran Turismo (USA) 2000.chd", "Gran Turismo 2000")
    }

    @Test fun plainName() = check("The Legend of Zelda Breath of the Wild.xci", "The Legend of Zelda Breath of the Wild")

    @Test fun hackWithParens() = check("Pokemon Ultra Violet (1.22) LSA (Fire Red Hack).gba", "Pokemon Ultra Violet LSA")

    @Test fun sortKeyIgnoresAccents() =
        assertEquals(TitleCleaner.sortKey("Pokemon: Emerald Version"), TitleCleaner.sortKey("Pokémon Emerald Version"))

    @Test fun sortKeyDropsArticleAndPunctuation() =
        assertEquals("simpsons hit run", TitleCleaner.sortKey("The Simpsons: Hit & Run"))
}
