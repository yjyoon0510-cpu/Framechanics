package org.framechanics.app.lategate

import java.io.File

/**
 * Local orchestration for an admitted Gate 4 event graph when no later-stage observations were
 * supplied.  It deliberately writes explicit refusals rather than interpreting image-space event
 * candidates as metric mechanics, audio, shared-body, or mass evidence.
 */
class LateGateRefusalCoordinator(
    private val store: LateGateDerivedStore,
) {
    fun emitForEventGraph(eventProductFile: File, sourceRoots: List<File>): List<File> {
        val source = LateGateSourceReader.admit(eventProductFile)
        val envelopes = LineageScientificExecutor.refusals(source.lineageContext).map { LateGateAdapters.envelope(source, it) }
        return envelopes.map { envelope ->
            val run = store.createRun(envelope.stage, source.source.sessionId, sourceRoots)
            store.write(run, envelope)
        }
    }
}
