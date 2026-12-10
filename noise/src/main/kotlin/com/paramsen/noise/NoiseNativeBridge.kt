package com.paramsen.noise

/**
 * JNI interface
 *
 * @author Pär Amsen 06/2017
 */
public object NoiseNativeBridge {
    init {
        System.loadLibrary("noise")
    }

    public external fun realConfig(inputLength: Int): Long
    public external fun realConfigDispose(cfgPointer: Long)
    public external fun real(`in`: FloatArray, out: FloatArray, cfgPointer: Long)

    public external fun imaginaryConfig(inputLength: Int): Long
    public external fun imaginaryConfigDispose(cfgPointer: Long)
    public external fun imaginary(`in`: FloatArray, out: FloatArray, cfgPointer: Long)
}
