package com.whitemoon319.ocvault.data.time

/** An isolated transport experiment. These are not sync kinds or operations on user records. */
@kotlinx.serialization.Serializable
internal data class SwapEndpoint(val body: BodyRef, val mind: MindRef, val revision: Long)

@kotlinx.serialization.Serializable
internal data class SwapPart(
    val id: String, val checkpoint: Long, val from: SwapEndpoint, val to: BodyRef, val expectedRevision: Long,
)

internal data class Swap(val id: String, val checkpoint: Long, val first: SwapEndpoint, val second: SwapEndpoint) {
    val outbound get() = SwapPart(id, checkpoint, first, second.body, second.revision)
    val inbound get() = SwapPart(id, checkpoint, second, first.body, first.revision)
    operator fun contains(part: SwapPart) = part == outbound || part == inbound
}

internal enum class Delivery { Waiting, Applied, Duplicate, Conflict }
