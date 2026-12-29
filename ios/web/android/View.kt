// Input constants and events, filled in by Page.kt.
@file:Suppress("unused", "UNUSED_PARAMETER")

package android.view

object InputDevice {
    const val SOURCE_CLASS_JOYSTICK = 0x10
    const val SOURCE_JOYSTICK = 0x1000010
}

object KeyEvent {
    const val KEYCODE_DPAD_UP = 19
    const val KEYCODE_DPAD_DOWN = 20
    const val KEYCODE_DPAD_LEFT = 21
    const val KEYCODE_DPAD_RIGHT = 22
    const val KEYCODE_DPAD_CENTER = 23
    const val KEYCODE_A = 29
    const val KEYCODE_D = 32
    const val KEYCODE_P = 44
    const val KEYCODE_R = 46
    const val KEYCODE_S = 47
    const val KEYCODE_W = 51
    const val KEYCODE_X = 52
    const val KEYCODE_Z = 54
    const val KEYCODE_SHIFT_LEFT = 59
    const val KEYCODE_SHIFT_RIGHT = 60
    const val KEYCODE_SPACE = 62
    const val KEYCODE_ENTER = 66
    const val KEYCODE_BUTTON_A = 96
    const val KEYCODE_BUTTON_B = 97
    const val KEYCODE_BUTTON_X = 99
    const val KEYCODE_BUTTON_Y = 100
    const val KEYCODE_BUTTON_R1 = 103
    const val KEYCODE_BUTTON_START = 108
    const val KEYCODE_BUTTON_SELECT = 109
    const val KEYCODE_ESCAPE = 111
    const val KEYCODE_NUMPAD_ENTER = 160
}

/** Either one finger's down, move or up, or the state of a gamepad's sticks. */
class MotionEvent(
    val actionMasked: Int,
    private val id: Int = 0,
    val x: Float = 0f,
    val y: Float = 0f,
    private val axes: FloatArray? = null,
) {
    val action get() = actionMasked
    val actionIndex get() = 0
    val pointerCount get() = 1

    fun getPointerId(i: Int) = id
    fun getX(i: Int) = x
    fun getY(i: Int) = y
    fun getAxisValue(axis: Int): Float = axes?.get(axis) ?: 0f
    fun isFromSource(source: Int) = axes != null && source and InputDevice.SOURCE_CLASS_JOYSTICK != 0

    companion object {
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1
        const val ACTION_MOVE = 2
        const val ACTION_CANCEL = 3
        const val ACTION_POINTER_DOWN = 5
        const val ACTION_POINTER_UP = 6
        // Indices into [axes], not Android's numbers.
        const val AXIS_X = 0
        const val AXIS_Y = 1
        const val AXIS_HAT_X = 2
        const val AXIS_HAT_Y = 3
    }
}
