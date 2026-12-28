package com.whitemoon319.ocvault.data.time

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

/** 雾港、镜海、灯塔用同一组共同节点。每例重新开两个或三个独立的在场身份。 */
class PresenceTimelineTest {
    private val harbor = HistoryRef.main("p")
    private val mirror = harbor.copy(trackId = "mirror")
    private val tower = harbor.copy(trackId = "tower")
    private val lin = BodyRef(harbor, "林照夜")
    private val shen = BodyRef(mirror, "沈渡")
    private val keeper = BodyRef(tower, "守灯人")
    private val rescue = OccurrenceRef(mirror, "救人")
    private val clocks = ParallelClock("p", mapOf(
        harbor to HistoryClock(listOf(ClockMark(0, 0, true), ClockMark(4, 4))),
        mirror to HistoryClock(listOf(ClockMark(0, 0, true), ClockMark(4, 8))),
        tower to HistoryClock(listOf(ClockMark(0, 0), ClockMark(1, 1, true), ClockMark(3, 1), ClockMark(4, 2))),
    ))
    private fun newStory() = PresenceTimeline(clocks, listOf(lin, shen, keeper))
    private val story = newStory()
    private fun PresenceTimeline.controller(body: BodyRef, node: Long) = at(body, node)!!.controller

    @Test fun rescueCreditsTheVisitorButBothBodiesKeepTheirOwnWounds() {
        assertTrue(story.borrow(1, lin, shen))
        assertNull(story.controller(lin, 1))
        assertEquals(lin.nativeMind, story.controller(shen, 1))
        assertEquals(setOf(shen.nativeMind), story.at(shen, 1)!!.observers)
        assertTrue(story.injure(2, lin, "原身受寒"))
        assertTrue(story.injure(2, shen, "左手受伤"))
        assertTrue(story.act(2, shen, rescue, setOf(lin.nativeMind)))
        assertTrue(story.returnHome(3, lin, shen))
        assertEquals(Participation(rescue, 2, shen, lin.nativeMind, setOf(lin.nativeMind)), story.participation(rescue))
        assertEquals(listOf("左手受伤"), story.at(shen, 4)!!.wounds)
        assertEquals(listOf("原身受寒"), story.at(lin, 4)!!.wounds)
        assertEquals(lin.nativeMind, story.controller(lin, 3))
        assertEquals(shen.nativeMind, story.controller(shen, 3))
        assertEquals(lin.nativeMind, story.controller(shen, 2))
        assertEquals(lin.nativeMind, story.controller(lin, 0))
        assertTrue(story.at(lin, 0)!!.wounds.isEmpty())
        assertTrue(story.witnessed(shen.nativeMind, 4).isEmpty())
        assertEquals(listOf(rescue), story.witnessed(lin.nativeMind, 4))
        assertTrue(story.witnessed(lin.nativeMind, 1).isEmpty())
        assertFalse(story.act(4, shen, rescue))
        assertFalse(story.injure(1, lin, "过期补写"))
    }

    @Test fun handOverDoesNotTransferThePriorControllersExperience() {
        val prior = OccurrenceRef(mirror, "旧事")
        assertTrue(story.act(0, shen, prior, setOf(shen.nativeMind)))
        assertTrue(story.borrow(1, lin, shen))
        assertFalse(story.handOver(2, shen, keeper.nativeMind))
        assertFalse(story.act(2, shen, rescue, setOf(keeper.nativeMind)))
        assertFalse(story.act(2, lin, OccurrenceRef(harbor, "离身时行动")))
        assertFalse(story.act(2, shen, rescue.copy(history = harbor)))
        assertTrue(story.act(2, shen, rescue, setOf(lin.nativeMind)))
        assertTrue(story.handOver(3, shen, shen.nativeMind))
        assertEquals(lin.nativeMind, story.participation(rescue)!!.actor)
        assertEquals(setOf(lin.nativeMind), story.at(shen, 3)!!.observers)
        assertTrue(story.returnHome(4, lin, shen))
        assertEquals(listOf(prior), story.witnessed(shen.nativeMind, 4))
        assertEquals(listOf(rescue), story.witnessed(lin.nativeMind, 4))
    }

    @Test fun deathWhileAwayBlocksReturnWithoutErasingTheVisitor() {
        assertTrue(story.borrow(1, lin, shen))
        assertTrue(story.injure(2, lin, "原身死亡", fatal = true))
        assertFalse(story.returnHome(3, lin, shen))
        assertFalse(story.at(lin, 3)!!.alive)
        assertEquals(lin.nativeMind, story.controller(shen, 3))
        assertTrue(story.act(3, shen, rescue))
        assertNull(story.previewSwap("dead", 4, lin, shen))
    }

    @Test fun resettingOnlyMirrorListsBorrowedMindAndLeavesBothHistoriesUnchanged() {
        assertTrue(story.borrow(1, lin, shen))
        assertTrue(story.injure(2, shen, "左手受伤"))
        assertTrue(story.act(2, shen, rescue, setOf(lin.nativeMind)))
        val review = story.reviewReset(mirror, 2, 0)!!
        assertEquals(setOf(shen), review.current.keys)
        assertEquals(listOf("左手受伤"), review.current.getValue(shen).wounds)
        assertEquals(BodyState(shen.nativeMind), review.earlier.getValue(shen))
        assertEquals(listOf(rescue), review.affectedActions.map { it.occurrence })
        assertEquals(lin.nativeMind, review.presentCrossings.single().mind)
        assertTrue(review.presentCrossings.single().homeAvailable)
        assertTrue(review.earlierCrossings.isEmpty())
        assertEquals(review, story.reviewReset(mirror, 2, 0))
        assertTrue(story.injure(3, lin, "原身死亡", fatal = true))
        assertFalse(story.reviewReset(mirror, 3, 0)!!.presentCrossings.single().homeAvailable)
        assertNull(story.reviewReset(mirror, 2, 0))
        assertEquals(lin.nativeMind, story.controller(shen, 3))
        assertFalse(story.at(lin, 3)!!.alive)
        assertEquals(listOf(rescue), story.witnessed(lin.nativeMind, 3))
    }

    @Test fun resetDoesNotInventAnUnalignedReturnOrForgetPendingExchange() {
        val isolated = PresenceTimeline(ParallelClock("p", mapOf(
            harbor to HistoryClock(listOf(ClockMark(1, 1))),
            mirror to HistoryClock(listOf(ClockMark(0, 0, true), ClockMark(4, 8))),
        )), listOf(lin, shen))
        assertTrue(isolated.borrow(1, lin, shen))
        val crossing = isolated.reviewReset(mirror, 2, 0)!!.presentCrossings.single()
        assertFalse(crossing.aligned)
        assertFalse(crossing.homeAvailable)
        assertNull(crossing.originState)
        assertFalse(isolated.returnHome(2, lin, shen))
        assertNull(isolated.reviewReset(harbor, 2, 0))
        val exchange = story.previewSwap("interrupted", 2, lin, shen)!!
        assertEquals(Delivery.Waiting, story.receive(exchange.outbound))
        assertEquals(listOf(exchange.id), story.reviewReset(mirror, 2, 0)!!.pendingSwaps)
        assertTrue(story.reviewReset(tower, 2, 0)!!.pendingSwaps.isEmpty())
        assertEquals(Delivery.Applied, story.receive(exchange.inbound))
        val swapped = story.reviewReset(mirror, 2, 0)!!
        assertTrue(swapped.pendingSwaps.isEmpty())
        assertEquals(2, swapped.presentCrossings.size)
        assertTrue(swapped.presentCrossings.none { it.homeAvailable })
    }

    @Test fun stoppedLocalTimeCanStillSeparateTwoHandoffs() {
        assertTrue(story.borrow(1, lin, keeper))
        assertTrue(story.handOver(2, keeper, keeper.nativeMind))
        assertTrue(story.returnHome(3, lin, keeper))
        assertEquals(listOf(1L, 1L, 1L), (1L..3L).map { clocks.at(tower, it) })
        assertEquals(lin.nativeMind, story.controller(keeper, 1))
        assertEquals(setOf(lin.nativeMind), story.at(keeper, 2)!!.observers)
        assertTrue(story.at(keeper, 3)!!.observers.isEmpty())
    }

    @Test fun unalignedRunsCannotMeetEvenWithTheSameDateOrId() {
        val other = lin.copy(history = harbor.copy(runId = "second"))
        val independent = PresenceTimeline(clocks, listOf(lin, other))
        assertNull(independent.at(other, 1))
        assertFalse(independent.borrow(1, lin, other))
        assertNull(independent.previewSwap("missing", 1, other, lin))
        assertNull(independent.previewSwap("self", 1, lin, lin))
        assertEquals(lin.nativeMind, independent.controller(lin, 1))
        assertThrows(IllegalArgumentException::class.java) {
            PresenceTimeline(clocks, listOf(lin, BodyRef(HistoryRef.main("other"), shen.id)))
        }
    }

    @Test fun twoReplicasAgreeAfterReorderingReplayAndAnInterruptedPair() {
        val operation = story.previewSwap("exchange", 2, lin, shen)!!
        val pair = listOf(operation.outbound, operation.inbound)
        for (parts in listOf(pair, pair.reversed())) {
            val peer = newStory()
            repeat(3) { assertEquals(Delivery.Waiting, peer.receive(parts.first())) }
            assertEquals(lin.nativeMind, peer.controller(lin, 2))
            assertEquals(shen.nativeMind, peer.controller(shen, 2))
            assertEquals(Delivery.Applied, peer.receive(parts.last()))
            for (part in parts) assertEquals(Delivery.Duplicate, peer.receive(part))
            assertEquals(shen.nativeMind, peer.controller(lin, 2))
            assertEquals(lin.nativeMind, peer.controller(shen, 2))
            assertEquals(lin.nativeMind, peer.controller(lin, 1))
            assertEquals(1L, peer.at(shen, 4)!!.revision)
            assertEquals(Delivery.Conflict, peer.receive(parts.first().copy(checkpoint = 3)))
        }
    }

    @Test fun replayingAnIsolatedInboxAfterInterruptionOnlyShowsCompleteFrames() {
        val operation = story.previewSwap("swap", 2, lin, shen)!!
        val codec = kotlinx.serialization.json.Json
        val log = mutableListOf<String>()
        fun reopen(): PresenceTimeline {
            val peer = newStory()
            log.forEach { peer.receive(codec.decodeFromString(SwapPart.serializer(), it)) }
            return peer
        }
        val initial = story.snapshot(2)
        log.add(codec.encodeToString(SwapPart.serializer(), operation.inbound))
        assertEquals(initial, reopen().snapshot(2))
        log.add(log.single())
        assertEquals(initial, reopen().snapshot(2))
        log.add(codec.encodeToString(SwapPart.serializer(), operation.outbound))
        val reopened = reopen()
        val complete = reopened.snapshot(2)
        assertEquals(lin.nativeMind, complete.getValue(shen)!!.controller)
        assertEquals(shen.nativeMind, complete.getValue(lin)!!.controller)
        assertEquals(keeper.nativeMind, complete.getValue(keeper)!!.controller)
        assertEquals(initial, reopened.snapshot(1))
        log.addAll(log.reversed())
        assertEquals(complete, reopen().snapshot(2))
    }

    @Test fun mismatchedEndpointAndStaleRevisionCannotCommit() {
        val plan = story.previewSwap("exchange", 3, lin, shen)!!
        assertEquals(Delivery.Waiting, story.receive(plan.outbound))
        assertEquals(Delivery.Conflict, story.receive(plan.inbound.copy(to = keeper)))
        assertEquals(Delivery.Conflict, story.receive(plan.inbound.copy(expectedRevision = 42)))
        assertTrue(story.injure(2, shen, "伤势已变"))
        assertEquals(Delivery.Conflict, story.receive(plan.inbound))
        assertEquals(lin.nativeMind, story.controller(lin, 3))
        assertEquals(shen.nativeMind, story.controller(shen, 3))
        val next = story.previewSwap("retry", 3, lin, shen)!!
        assertEquals(Delivery.Waiting, story.receive(next.outbound))
        assertEquals(Delivery.Applied, story.receive(next.inbound))
        assertEquals(listOf("伤势已变"), story.at(shen, 3)!!.wounds)
    }

    @Test fun competingOperationsCannotInstallTwoControllersForOneBody() {
        val a = story.previewSwap("left", 1, lin, shen)!!
        val b = story.previewSwap("right", 1, lin, keeper)!!
        for ((first, second) in listOf(a to b, b to a)) {
            val peer = newStory()
            assertEquals(Delivery.Waiting, peer.receive(first.outbound))
            assertEquals(Delivery.Waiting, peer.receive(second.inbound))
            assertEquals(Delivery.Applied, peer.receive(first.inbound))
            assertEquals(Delivery.Conflict, peer.receive(second.outbound))
            assertEquals(first.second.mind, peer.controller(lin, 1))
            assertEquals(second.second.mind, peer.controller(second.second.body, 1))
        }
    }

    @Test fun concurrentDeliveryAppliesOnce() {
        val pool = Executors.newFixedThreadPool(4)
        try {
            val swap = story.previewSwap("swap", 2, lin, shen)!!
            val start = CountDownLatch(1)
            val tasks = List(32) { n -> pool.submit<Delivery> {
                start.await()
                story.receive(if (n % 2 == 0) swap.inbound else swap.outbound)
            } }
            start.countDown()
            val replies = tasks.map { it.get(5, TimeUnit.SECONDS) }
            assertEquals(1, replies.count { it == Delivery.Applied })
            assertFalse(Delivery.Conflict in replies)
            assertEquals(shen.nativeMind, story.controller(lin, 2))
            assertEquals(lin.nativeMind, story.controller(shen, 2))
        } finally { pool.shutdownNow() }
    }
}
