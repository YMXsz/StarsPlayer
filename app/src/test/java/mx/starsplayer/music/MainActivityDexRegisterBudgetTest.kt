package mx.starsplayer.music

import java.lang.reflect.Modifier
import org.junit.Assert.assertTrue
import org.junit.Test

/** DEX invoke-range encodes its argument word count in an unsigned byte. */
class MainActivityDexRegisterBudgetTest {
    @Test
    fun generatedComposeClosuresFitDexArgumentRegisterBudget() {
        val oversized = MainActivity::class.java.declaredMethods.map { method ->
            val receiverWords = if (Modifier.isStatic(method.modifiers)) 0 else 1
            val words = receiverWords + method.parameterTypes.sumOf { type ->
                if (type == Long::class.javaPrimitiveType || type == Double::class.javaPrimitiveType) 2 else 1
            }
            method.name to words
        }.filter { (_, words) -> words > 255 }
        assertTrue("DEX invocation exceeds 255 register words: $oversized", oversized.isEmpty())
    }
}
