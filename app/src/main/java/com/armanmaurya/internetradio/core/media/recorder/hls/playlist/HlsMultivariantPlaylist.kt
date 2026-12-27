package com.armanmaurya.internetradio.core.media.recorder.hls.playlist

/** The qualities a station offers, each with a list of pieces of its own. */
internal class HlsMultivariantPlaylist(val variants: List<Variant>, val audios: List<Rendition>) {

    class Variant(
        val url: String,
        val bandwidth: Int,
        /** Which kinds of audio and video it has, such as `avc1.42e00a,mp4a.40.2`, if the station says so. */
        val codecs: String?,
        /** Which of the [audios] belong to it, if the sound comes separately. */
        val audioGroupId: String?
    )

    class Rendition(
        /** Null if the variant itself has this sound in it. */
        val url: String?,
        val groupId: String?,
        val isDefault: Boolean
    )
}
