package com.fanqie.uploader

import android.app.Application
import com.fanqie.uploader.data.repository.NovelRepository
import com.fanqie.uploader.upload.FloatingControlService
import com.fanqie.uploader.upload.UploadController

class FanqieUploaderApp : Application() {
    lateinit var repository: NovelRepository
        private set

    lateinit var uploadController: UploadController
        private set

    override fun onCreate() {
        super.onCreate()
        FloatingControlService.ensureChannels(this)
        repository = NovelRepository(this)
        uploadController = UploadController(this, repository)
    }
}
