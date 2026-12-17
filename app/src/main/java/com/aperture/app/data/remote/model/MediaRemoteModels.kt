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
    val averageHueLight: String? = null,
    val averageHueDark: String? = null,
)

@Serializable
data class PlayUrlModel(
    val playUrl: String? = null,
    val urlType: String = "",
)

@Serializable
data class MiniSubjectModel(
    val subjectId: String = "",
    val title: String = "",
    val releaseDate: String = "",
    val genre: JsonElement? = null,
    val cover: ImageModel? = null,
    val subjectType: Int = 0,
    val detailUrl: String? = null,
    val playUrl: PlayUrlModel? = null,
    val duration: Int? = null,
)

@Serializable
data class HomepageSubjectModel(
    val subjectId: String = "",
    val title: String = "",
    val releaseDate: String = "",
    val genre: JsonElement? = null,
    val cover: ImageModel? = null,
    val subjectType: Int = 0,
    val detailUrl: String? = null,
    val playUrl: PlayUrlModel? = null,
    val duration: Int? = null,
    val rate: Int = 0,
    val imdbRate: String = "",
    val imdbRatingValue: String = "",
    val seconds: Int = 0,
    val description: String = "",
    val countryName: String = "",
    val hasResource: Boolean = false,
    val corner: String = "",
    val tag: String = "",
)

@Serializable
data class BannerItemModel(
    val image: ImageModel? = null,
    val content: String = "",
    val deepLink: String = "",
    val subjectId: String = "",
    val hasResource: Boolean = false,
    val subject: MiniSubjectModel? = null,
)

@Serializable
data class BannerModel(
    val interval: String = "",
    val autoPlay: Boolean = true,
    val banners: List<BannerItemModel> = emptyList(),
    val style: String = "",
)

@Serializable
data class CustomDataItemModel(
    val image: ImageModel? = null,
    val content: String = "",
    val deepLink: String = "",
    val subjectId: String = "",
    val hasResource: Boolean = false,
    val subject: MiniSubjectModel? = null,
)

@Serializable
data class CustomDataModel(
    val rowCount: Int = 0,
    val items: List<CustomDataItemModel>? = null,
    val hiddenTitle: Boolean = false,
    val showLine: Int = 0,
)

@Serializable
data class HomepageSectionModel(
    val type: String = "",
    val position: Int = 0,
    val title: String = "",
    val subjects: List<HomepageSubjectModel> = emptyList(),
    val banner: BannerModel? = null,
    val customData: CustomDataModel? = null,
    val styleTemplate: String? = null,
)

@Serializable
data class RootHomepageModel(
    val tabId: Int = 0,
    val items: List<HomepageSectionModel> = emptyList(),
    val version: String = "",
    val trendingTitle: String = "",
    val groupPos: Int = 0,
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
    val width: Int = 0,
    val height: Int = 0,
    val size: Long = 0L,
    val fps: Int = 0,
    val bitrate: Int = 0,
    val type: Int = 0,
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
data class SeasonsModel(
    val subjectId: String = "",
    val subjectType: Int = 0,
    val seasons: List<SeasonItemModel> = emptyList(),
)

@Serializable
data class ResultsSubjectModel(
    val subjectId: String = "",
    val subjectType: Int = 0,
    val title: String = "",
    val description: String = "",
    val releaseDate: String = "",
    val duration: String = "",
    val genre: JsonElement? = null,
    val cover: ImageModel? = null,
    val countryName: String = "",
    val language: JsonElement? = null,
    val imdbRatingValue: String = "",
    val staffList: List<StaffModel> = emptyList(),
    val hasResource: Boolean = false,
    val durationSeconds: Int = 0,
    val stills: ImageModel? = null,
    val trailer: TrailerModel? = null,
    val contentRating: String = "",
    val postTitle: String = "",
    val aka: String = "",
    @SerialName("seNum") val seasonNumbers: Int = 0,
    val viewers: Long = 0L,
    val category: String = "",
    val corner: String = "",
    val detailUrl: String? = null,
    val playUrl: PlayUrlModel? = null,
    val season: Int = 0,
    val dubs: List<DubModel> = emptyList(),
)

@Serializable
data class RootSearchResultsModel(
    val pager: PagerModel = PagerModel(),
    val items: List<ResultsSubjectModel> = emptyList(),
    val subjectType: Int = 0,
)

@Serializable
data class VideoFileMetadata(
    val episode: Int = 0,
    val title: String = "",
    val resourceLink: String = "",
    val linkType: Int = 0,
    val size: Long = 0L,
    val uploadBy: String = "",
    val resourceId: String = "",
    val postId: String = "",
    val se: Int = 0,
    val ep: Int = 0,
    val sourceUrl: String = "",
    val resolution: Int = 0,
    val codecName: String = "",
    val duration: Int = 0,
    val requireMemberType: Int = 0,
)

@Serializable
data class RootDownloadableFilesDetailModel(
    val pager: PagerModel = PagerModel(),
    val list: List<VideoFileMetadata> = emptyList(),
    val subjectId: String = "",
    val subjectType: Int = 0,
    val subjectTitle: String = "",
    val totalEpisode: Int = 0,
    val description: String = "",
    val releaseDate: String = "",
    val countryName: String = "",
    val durationSeconds: Int = 0,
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
data class RootCaptionFileMetadata(
    val extCaptions: List<CaptionFileMetadata> = emptyList(),
    val subjectId: String = "",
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
data class RootPlayInfoModel(
    val streams: List<PlayInfoStream> = emptyList(),
    val streamList: List<PlayInfoStream> = emptyList(),
    val hls: List<PlayInfoStream> = emptyList(),
    val dash: List<PlayInfoStream> = emptyList(),
    val signCookie: String = "",
    val hasResource: Boolean = false,
    val freeNum: Int = 0,
)
