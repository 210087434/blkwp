package com.blkwp.lockdown;

interface ILockdownShellService {
    int exec(String command) = 1;
    void destroy() = 16777114;
}
