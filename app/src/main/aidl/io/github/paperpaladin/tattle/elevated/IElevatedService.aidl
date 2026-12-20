// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated;

// The Shizuku user service. It runs in a process started by Shizuku with the shell (or root) uid.
// Transaction 16777114 for destroy is the number the Shizuku-API README says to use in AIDL; once one method has
// an explicit number, AIDL needs one on every method.
interface IElevatedService {
    // Runs a fixed command with sh -c and returns the packed result described in ElevatedOutput.kt.
    String run(String command, long timeoutMs) = 1;

    // Called by Shizuku when the service is unbound with remove set. Ends the service process.
    void destroy() = 16777114;
}
