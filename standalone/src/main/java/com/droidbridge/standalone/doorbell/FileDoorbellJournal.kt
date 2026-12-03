package com.droidbridge.standalone.doorbell

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/** The caller supplies an existing app-private directory owned by the Runtime process. */
internal class FileDoorbellJournal(private val directory: Path) : DoorbellJournal {
    private val file = directory.resolve("mochi-doorbell.state")

    override fun read(): DoorbellState {
        val stream = try {
            Files.newInputStream(file)
        } catch (_: NoSuchFileException) {
            return DoorbellState()
        }
        return DataInputStream(stream.buffered()).use { input ->
            if (input.readInt() != 1) throw IOException("Unknown Doorbell journal version")
            val window = if (input.readBoolean()) {
                DoorbellWindow(DoorbellTime(input.readLong(), input.readLong(), input.readInt()))
            } else null
            val claim = if (input.readBoolean()) {
                DoorbellClaim(input.readUTF(), input.readLong(), DoorbellDelivery.valueOf(input.readUTF()))
            } else null
            val count = input.readInt()
            if (count !in 0..256) throw IOException("Invalid Doorbell replay count")
            val recent = buildMap {
                repeat(count) { put(input.readUTF(), input.readLong()) }
            }
            if (input.read() != -1 || recent.size != count) throw IOException("Invalid Doorbell journal")
            DoorbellState(window, claim, recent)
        }
    }

    override fun write(state: DoorbellState): Boolean {
        val temp = directory.resolve("mochi-doorbell.pending")
        return try {
            DataOutputStream(Files.newOutputStream(temp).buffered()).use { output ->
                output.writeInt(1)
                output.writeBoolean(state.window != null)
                state.window?.started?.let {
                    output.writeLong(it.wallMillis)
                    output.writeLong(it.elapsedMillis)
                    output.writeInt(it.bootCount)
                }
                output.writeBoolean(state.lastClaim != null)
                state.lastClaim?.let {
                    output.writeUTF(it.eventId)
                    output.writeLong(it.acceptedAtMillis)
                    output.writeUTF(it.delivery.name)
                }
                output.writeInt(state.recentEvents.size)
                for ((id, time) in state.recentEvents) {
                    output.writeUTF(id)
                    output.writeLong(time)
                }
            }
            FileChannel.open(temp, StandardOpenOption.WRITE).use { it.force(true) }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            FileChannel.open(directory, StandardOpenOption.READ).use { it.force(true) }
            true
        } catch (_: IOException) {
            false
        }
    }
}
