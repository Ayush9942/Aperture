package com.aperture.app.data.remote.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class ApiEnvelope<T>(
    val code: Int = -1,
    val message: String = "",
    val data: T? = null,
)

@Serializable
data class ImageModel(
    val url: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val size: Long = 0L,
    val format: String = "",
    val thumbnail: String = "",
)

@Serializable
data class H5SubjectModel(
    val subjectId: String = "",
    val subjectType: Int = 0,
    val title: String = "",
    val description: String = "",
    val releaseDate: String = "",
    val duration: Int = 0,
    val durationSeconds: Int = 0,
    val genre: JsonElement? = null,
    val cover: ImageModel? = null,
    val stills: ImageModel? = null,
    val countryName: String = "",
    val imdbRatingValue: String = "",
    val detailPath: String = "",
    val corner: String = "",
    val hasResource: Boolean = false,
    val contentRating: String = "",
    val restrictLevel: String = "",
    val tag: String = "",
    val aka: String = "",
    @SerialName("seNum") val seasonNumbers: Int = 0,
    val dubs: List<DubModel> = emptyList(),
    val trailer: JsonElement? = null,
)

@Serializable
data class H5BannerItemModel(
    val image: ImageModel? = null,
    val title: String = "",
    val subjectId: String = "",
    val detailPath: String = "",
    val subject: H5SubjectModel? = null,
)

@Serializable
data class H5BannerContainerModel(
    val items: List<H5BannerItemModel> = emptyList(),
)

@Serializable
data class H5OperatingSectionModel(
    val type: String = "",
    val position: Int = 0,
    val title: String = "",
    val subjects: List<H5SubjectModel> = emptyList(),
    val items: List<H5SubjectModel> = emptyList(),
    val list: List<H5SubjectModel> = emptyList(),
    val subjectList: List<H5SubjectModel> = emptyList(),
    val banner: H5BannerContainerModel? = null,
)

@Serializable
data class H5HomeDataModel(
    val operatingList: List<H5OperatingSectionModel> = emptyList(),
    val items: List<H5SubjectModel> = emptyList(),
    val subjects: List<H5SubjectModel> = emptyList(),
    val banners: List<H5BannerItemModel> = emptyList(),
)

@Serializable
data class PagerModel(
    val hasMore: Boolean = false,
    val nextPage: Int = 1,
    val page: Int = 1,
    val perPage: Int = 20,
    val totalCount: Int = 0,
)

@Serializable
data class H5SearchDataModel(
    val pager: PagerModel = PagerModel(),
    val items: List<H5SubjectModel> = emptyList(),
    val list: List<H5SubjectModel> = emptyList(),
    val subjects: List<H5SubjectModel> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class StaffModel(
    val staffId: String = "",
    val staffType: Int = 0,
    val name: String = "",
    val character: String = "",
    val avatarUrl: String? = null,
)

@Serializable
data class DubModel(
    val subjectId: String = "",
    val lanName: String = "",
    val lanCode: String = "",
    val original: Boolean = false,
    val type: Int = 0,
)

@Serializable
data class VideoAddressModel(
    val videoId: String = "",
    val definition: String = "",
    val url: String = "",
    val duration: Int = 0,
)

@Serializable
data class TrailerModel(
    @SerialName("VideoAddress") val videoAddress: VideoAddressModel? = null,
    val cover: ImageModel? = null,
)

@Serializable
data class ResolutionItemModel(
    val resolution: Int = 0,
    val epNum: Int = 0,
)

@Serializable
data class SeasonItemModel(
    val se: Int = 1,
    val maxEp: Int = 0,
    val allEp: String = "",
    val resolutions: List<ResolutionItemModel> = emptyList(),
)

@Serializable
data class H5ResourceInfoModel(
    val seasons: List<SeasonItemModel> = emptyList(),
    val source: String = "",
    val uploadBy: String = "",
)

@Serializable
data class H5DetailDataModel(
    val subject: H5SubjectModel? = null,
    val stars: List<StaffModel> = emptyList(),
    val resource: H5ResourceInfoModel? = null,
)

@Serializable
data class PlayInfoStream(
    val id: String = "",
    val format: String = "",
    val url: String = "",
    val resolutions: String = "",
    val size: String = "",
    val duration: Int = 0,
    val codecName: String = "",
)

@Serializable
data class RemoteSkipSegmentModel(
    val type: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val startSec: Double = 0.0,
    val endSec: Double = 0.0,
    val label: String = "",
)

@Serializable
data class H5PlayDataModel(
    val streams: List<PlayInfoStream> = emptyList(),
    val hls: List<PlayInfoStream> = emptyList(),
    val dash: List<PlayInfoStream> = emptyList(),
    val hasResource: Boolean = false,
    val freeNum: Int = 0,
    val limited: Boolean = false,
    val skipSegments: List<RemoteSkipSegmentModel> = emptyList(),
)

@Serializable
data class CaptionFileMetadata(
    val id: String = "",
    val lan: String = "",
    val lanName: String = "",
    val url: String = "",
    val size: Long = 0L,
    val delay: Int = 0,
)

@Serializable
data class H5CaptionDataModel(
    val captions: List<CaptionFileMetadata> = emptyList(),
)

@Serializable
data class H5SearchSuggestItem(
    val type: Int = 0,
    val word: String = "",
    val title: String = "",
    val keyword: String = "",
    val subject: H5SubjectModel? = null,
)

@Serializable
data class H5SearchSuggestDataModel(
    val items: List<H5SearchSuggestItem> = emptyList(),
    val list: List<H5SearchSuggestItem> = emptyList(),
)
