package me.rerere.rikkahub.web.routes

import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.web.BadRequestException
import me.rerere.rikkahub.web.ConflictException
import me.rerere.rikkahub.web.NotFoundException
import me.rerere.rikkahub.web.dto.SelectMessageNodeRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.uuid.Uuid

class SelectMessageNodeRequestTest {
    @Test
    fun `selection forwards the target ID and never retries a shifted index`() {
        val b = Uuid.random()
        val c = Uuid.random()
        val request = JsonInstant.decodeFromString<SelectMessageNodeRequest>(
            """{"selectIndex":1,"expectedMessageId":"$b"}""",
        )
        val afterDeletingA = listOf(b, c)
        var attempts = 0
        val conflict = assertThrows(ConflictException::class.java) {
            request.selectBranch { index, expectedId ->
                attempts++
                assertEquals(1, index)
                assertEquals(b, expectedId)
                if (afterDeletingA[index] != expectedId) throw BadRequestException("Message branch changed")
            }
        }
        assertEquals(409, conflict.status.value)
        assertEquals(1, attempts)
    }

    @Test
    fun `removed index or node also requires a refresh`() {
        val request = SelectMessageNodeRequest(1, Uuid.random().toString())
        assertThrows(ConflictException::class.java) {
            request.selectBranch { _, _ -> throw BadRequestException("Invalid selectIndex") }
        }
        assertThrows(ConflictException::class.java) {
            request.selectBranch { _, _ -> throw NotFoundException("Message node not found") }
        }
    }

    @Test
    fun `malformed ID cannot fall back to index only selection`() {
        assertThrows(BadRequestException::class.java) {
            SelectMessageNodeRequest(1, "bad-id").selectBranch { _, _ -> error("Unexpected selection") }
        }
    }

    @Test
    fun `legacy index only clients retain their request and error semantics`() {
        val request = JsonInstant.decodeFromString<SelectMessageNodeRequest>("""{"selectIndex":1}""")
        assertThrows(BadRequestException::class.java) {
            request.selectBranch { index, expectedId ->
                assertEquals(1, index)
                assertNull(expectedId)
                throw BadRequestException("Invalid selectIndex")
            }
        }
    }
}
