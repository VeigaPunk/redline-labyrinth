import android.content.Context
import android.graphics.Canvas
import com.veigapunk.redline.Haptics
import com.veigapunk.redline.PrefsStore
import com.veigapunk.redline.audio.AudioEngine
import com.veigapunk.redline.game.Game
import kotlin.math.abs
import web.WebGame
import web.density
import web.keepScreenOn
import web.otherAudioPlaying
import web.play

/** The iPhone's GameView.kt and MainActivity.kt. */
private class RedlineLabyrinth : WebGame {
    private val game = Game(PrefsStore(Context()), AudioEngine(::otherAudioPlaying), Haptics(Context()))
    private var last = 0L

    init {
        keepScreenOn(true)
    }

    override fun resize(width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int) =
        game.resize(width, height, left, top, right, bottom, density)

    override fun frame(canvas: Canvas, nanos: Long) {
        if (last != 0L) game.update((nanos - last) / 1e9f)
        last = nanos
        game.draw(canvas)
    }

    override fun down(id: Int, x: Float, y: Float) { game.pointerDown(id, x, y) }
    override fun move(id: Int, x: Float, y: Float) { game.pointerMove(id, x, y) }
    override fun up(id: Int, x: Float, y: Float) { game.pointerUp(id, x, y) }
    override fun cancel() { game.pointerCancel() }
    override fun cancel(id: Int) { game.cancelPointer(id) }
    override fun key(code: Int, pressed: Boolean, repeat: Boolean) = game.key(code, pressed)
    override fun axes(x: Float, y: Float, hatX: Float, hatY: Float) {
        val hat = abs(hatX) > 0.5f || abs(hatY) > 0.5f
        game.axes(if (hat) hatX else x, if (hat) hatY else y)
    }
    override fun pause() = game.suspend()
    override fun resume() { last = 0L }
}

fun main() = play { RedlineLabyrinth() }
