package dev.lilt

import org.junit.Assert.*
import org.junit.Test

class ThreadFoldTest {
    private val thread = parseDiscussion("""{"id":1,"children":[
        {"id":2,"author":"A","text":"parent","children":[
          {"id":3,"author":"B","text":"child","children":[
            {"id":4,"author":"C","text":"grandchild"}]},
          {"id":5,"author":"D","text":"sibling"}]},
        {"id":6,"author":"E","text":"another root","children":[
          {"id":7,"author":"F","text":"another child"}]}
    ]}""", "1")

    private fun ids(vararg folded: String) = thread.visible(folded.toSet()).map { it.id }

    @Test fun countsOnlyIncludedRepliesAndSkipsOneBranchAtATime() {
        assertEquals(listOf(3, 1, 0, 0, 1, 0), thread.replies.map { it.descendants })
        assertEquals(listOf("2", "6", "7"), ids("2"))
        assertEquals(listOf("2", "6"), ids("2", "6"))
        assertEquals(listOf("2", "3", "5", "6"), ids("3", "6"))
        assertEquals(ids(), ids("4", "missing"))
    }

    @Test fun foldingAndReopeningAParentRespectsNestedFolds() {
        val nested = setOf("3")
        val parent = thread.replies.first()
        assertEquals(listOf("2", "6", "7"), thread.visible(nested + "2").map { it.id })
        val page = thread.visible(nested, start = 1, end = 1 + parent.descendants)
        assertEquals(listOf("3", "5"), page.map { it.id })
        assertEquals(listOf("2", "3", "5", "6", "7"), ids("3"))
        assertEquals(thread.replies, thread.visible(emptySet()))
    }

    @Test fun deletedSiblingsDoNotStealAnotherBranch() {
        val removed = parseDiscussion("""{"id":10,"children":[
            {"id":11,"author":"P","text":"parent","children":[
                {"id":12,"deleted":true,"children":[{"id":13,"author":"Q","text":"child"}]}]},
            {"id":14,"author":null,"children":[{"id":15,"author":"Z","text":"other branch"}]}
        ]}""", "10")
        assertEquals(listOf(1, 0, 0), removed.replies.map { it.descendants })
        assertEquals(listOf("11", "15"), removed.visible(setOf("11")).map { it.id })
    }

    @Test fun limitedPageNeverCountsUnloadedReplies() {
        val children = (3..153).joinToString { """{"id":$it,"author":"A","text":"hi"}""" }
        val partial = parseDiscussion("""{"id":1,"children":[
            {"id":2,"author":"A","text":"root","children":[$children]}]}""", "1")
        assertTrue(partial.limited)
        assertEquals(119, partial.replies.first().descendants)
        assertEquals("2", partial.visible(setOf("2")).single().id)
    }
}
