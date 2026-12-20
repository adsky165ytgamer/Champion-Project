package com.supercore.service.pkg;

import com.supercore.service.pkg.IUpdateStatusCallback;

interface ISuperCoreConnector {
    void registerAndCheckUpdate(String githubRepoUrl, IUpdateStatusCallback callback);
    void onAppSessionStart();
    void unregisterApp();
}
