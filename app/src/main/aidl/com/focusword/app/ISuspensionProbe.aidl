package com.focusword.app;

interface ISuspensionProbe {
    void destroy() = 16777114;
    String setTestSuspended(boolean suspended) = 1;
    String tryTestLaunch() = 2;
    String changeSelectedPackage(String packageName, boolean suspend) = 3;
}
