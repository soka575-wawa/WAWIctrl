package com.wiwi.wawictrl.android;

interface IHidUserService {
    String startDevice() = 1;
    void sendReport(in byte[] report) = 2;
    void stopDevice() = 3;
    // Shizuku reserved destroy transaction.
    void destroy() = 16777114;
}
