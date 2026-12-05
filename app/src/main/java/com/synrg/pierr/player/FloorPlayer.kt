package com.synrg.pierr.player

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player

/**
 * The player as its controls and Android's media controls see it: seeks never go before [floorMs].
 * A download of only the rest of a video has nothing before that (a hole in the file).
 */
class FloorPlayer(player: Player) : ForwardingPlayer(player) {
    @Volatile
    var floorMs = 0L

    override fun seekTo(positionMs: Long) = super.seekTo(positionMs.coerceAtLeast(floorMs))

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) = super.seekTo(mediaItemIndex, positionMs.coerceAtLeast(floorMs))

    override fun seekBack() = super.seekTo((currentPosition - seekBackIncrement).coerceAtLeast(floorMs))

    // There is one video: "previous" and "the default position" are its start.
    override fun seekToPrevious() = if (floorMs > 0) super.seekTo(floorMs) else super.seekToPrevious()

    override fun seekToDefaultPosition() = if (floorMs > 0) super.seekTo(floorMs) else super.seekToDefaultPosition()
}
