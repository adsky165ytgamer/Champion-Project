package com.supercore.service.pkg;

oneway interface IUpdateStatusCallback {
    void onStatus(String packageName, String state, String detail);
}
