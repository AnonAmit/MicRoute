package com.microute.android;

interface IMicRouteUserService {
    void destroy() = 16777114;

    int applyPreferredInput(int deviceType, String address, in int[] capturePresets) = 1;

    int clearPreferredInputs(in int[] capturePresets) = 2;

    String[] getPreferredPresets(in int[] capturePresets) = 3;

    String getLastError() = 4;
}
