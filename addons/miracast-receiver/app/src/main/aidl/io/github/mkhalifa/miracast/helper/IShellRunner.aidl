package io.github.mkhalifa.miracast.helper;

/** Shell-uid command runner run by Shizuku for maintenance; destroy() uses the transaction code Shizuku sends on removal. */
interface IShellRunner {
    void destroy() = 16777114;
    String run(String command) = 1;
}
