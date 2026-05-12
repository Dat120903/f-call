package com.fcall.app.core

import java.io.DataOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

object RootManager {

    private var rootAvailable: Boolean? = null

    /**
     * Checks if the device is rooted and the app has been granted SU permissions.
     * Silent check (tries to echo).
     * @param forceCheck If true, bypasses the cache and performs a real check.
     */
    fun isRootAvailable(forceCheck: Boolean = false): Boolean {
        if (!forceCheck && rootAvailable != null) return rootAvailable!!
        rootAvailable = executeRootCommand("echo root_check")
        return rootAvailable!!
    }

    /**
     * Executes a command with Superuser (su) privileges.
     * @param command The shell command to execute.
     * @return True if command signed off with exit code 0, False otherwise.
     */
    fun executeRootCommand(command: String): Boolean {
        var process: Process? = null
        var os: DataOutputStream? = null
        
        return try {
            // Request SU shell
            process = Runtime.getRuntime().exec("su")
            os = DataOutputStream(process.outputStream)
            
            // Write commands
            os.writeBytes(command + "\n")
            os.writeBytes("exit\n") // Important to close the shell
            os.flush()
            
            // Wait for execution with timeout to prevent hanging
            val processFinished = process.waitFor(5, TimeUnit.SECONDS)
            
            if (processFinished) {
                process.exitValue() == 0
            } else {
                process.destroy()
                false
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            try {
                os?.close()
                // Process destroy is handled above if timeout, or implicit after exit
            } catch (e: IOException) {
                // Ignore close errors
            }
        }
    }

    /**
     * Executes a command with SU and returns the output.
     */
    fun executeRootCommandWithOutput(command: String): String {
        return try {
            val process = Runtime.getRuntime().exec("su")
            val os = DataOutputStream(process.outputStream)
            
            os.writeBytes(command + "\n")
            os.writeBytes("exit\n")
            os.flush()
            
            val reader = java.io.BufferedReader(java.io.InputStreamReader(process.inputStream))
            val output = StringBuilder()
            var line: String? = reader.readLine()
            while (line != null) {
                output.append(line).append("\n")
                line = reader.readLine()
            }
            
            process.waitFor(10, TimeUnit.SECONDS)
            os.close()
            reader.close()
            output.toString()
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }
}
