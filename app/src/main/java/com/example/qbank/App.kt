package com.example.qbank

import android.app.Application

class App : Application() {
    val db: AppDatabase by lazy { AppDatabase.build(this) }
    val repo: QuestionRepository by lazy { QuestionRepository(db.questionDao()) }
}
