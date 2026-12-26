package com.wiwi.wawictrl.android;

interface IHidUserService {
    String startDevice() = 1;
    void sendReport(in byte[] report) = 2;
    void stopDevice() = 3;
    String startMotionDevice() = 4;
    void sendMotionSamples(int sequence, int flags, int accelRawPerG, int gyroRawPerDpsX1000, in long[] timestampsUs, in int[] sensorTypes, in int[] x, in int[] y, in int[] z) = 5;
    void stopMotionDevice() = 6;
    String startGlobalMotionInjection() = 7;
    void sendGlobalMotionSamples(int sequence, int flags, int accelRawPerG, int gyroRawPerDpsX1000, in long[] timestampsUs, in int[] sensorTypes, in int[] x, in int[] y, in int[] z) = 8;
    String stopGlobalMotionInjection() = 9;
    // Shizuku reserved destroy transaction.
    void destroy() = 16777114;
}
