package org.framechanics.app.production

import java.io.File
import java.security.MessageDigest

/** Direct app-private readiness probe.  It is not a campaign run and cannot invoke RV code. */
internal object PostV17ReverificationV4AdminProbe {
    enum class Outcome { PASS, CREATE_FAILED, WRITE_FAILED, READ_FAILED, CONTENT_MISMATCH, DELETE_FAILED, DELETE_VERIFICATION_FAILED }
    data class Result(val outcome: Outcome, val bytes: Int, val sha256: String)
    fun root(files: File) = File(files, PostV17ReverificationV4DurableRunStore.CAMPAIGN)
    fun run(files: File, nonce: String): Result {
        val r=root(files); if(!r.isDirectory&&!r.mkdirs()) return Result(Outcome.CREATE_FAILED,0,"")
        val f=File(r,".v4_admin_probe_$nonce"); val payload="FRAMECHANICS_V4_ADMIN:$nonce".toByteArray()
        try { f.outputStream().use { it.write(payload); it.flush() } } catch(_:Exception){return Result(Outcome.WRITE_FAILED,0,"")}
        val actual=try{f.readBytes()}catch(_:Exception){return Result(Outcome.READ_FAILED,0,"")}
        if(!actual.contentEquals(payload))return Result(Outcome.CONTENT_MISMATCH,actual.size,sha(actual))
        if(!f.delete())return Result(Outcome.DELETE_FAILED,actual.size,sha(actual))
        if(f.exists())return Result(Outcome.DELETE_VERIFICATION_FAILED,actual.size,sha(actual))
        return Result(Outcome.PASS,payload.size,sha(payload))
    }
    private fun sha(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02X".format(it)}
}
