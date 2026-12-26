package com.armanmaurya.internetradio.domain.update.repository

import com.armanmaurya.internetradio.domain.update.model.GithubRelease

interface UpdateRepository {
    suspend fun getLatestRelease(isNightly: Boolean = false): GithubRelease?
}
