package com.mkx.hrttracker.data.reportscan

import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The play flavor binds a [BloodReportScanner]; the other flavors leave it absent. */
@Module
@InstallIn(SingletonComponent::class)
abstract class BloodReportScannerModule {
    @BindsOptionalOf
    abstract fun bloodReportScanner(): BloodReportScanner
}
