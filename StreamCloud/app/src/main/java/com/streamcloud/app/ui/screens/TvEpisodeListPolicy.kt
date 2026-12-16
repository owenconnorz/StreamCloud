package com.streamcloud.app.ui.screens

import com.streamcloud.app.data.api.TmdbEpisode

internal fun distinctTvEpisodesByNumber(episodes: List<TmdbEpisode>): List<TmdbEpisode> =
    episodes.distinctBy { it.seasonNumber to it.episodeNumber }
