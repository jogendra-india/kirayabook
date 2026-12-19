package com.kirayabook.app.share

import android.content.Context
import com.kirayabook.app.AppContainer
import com.kirayabook.app.data.BackupData

/** The .kbk contents with the owner profile and photo files added (spec: a JSON export plus photos). */
object BackupIO {
    suspend fun full(ctx: Context, c: AppContainer): BackupData {
        val data = c.repo.exportData()
        val s = c.settingsStore.get()
        val names = data.photos.filter { it.deletedAt == null }.map { it.fileName } + listOf(s.signatureFile, s.logoFile)
        return data.copy(owner = c.settingsStore.ownerBackup(s), photoFiles = Photos.encode(ctx, names))
    }

    /** Replaces everything with the backup: tables, owner profile and photos. */
    suspend fun restore(ctx: Context, c: AppContainer, data: BackupData) {
        Photos.decode(ctx, data.photoFiles)
        c.repo.importData(data.copy(photoFiles = emptyMap()))
        data.owner?.let { c.settingsStore.restoreOwner(it) }
        val s = c.settingsStore.get()
        Photos.purge(ctx, c.repo.referencedFiles(listOf(s.signatureFile, s.logoFile)))
    }
}
