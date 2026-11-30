package com.example.edmotor.online

internal data class OnlineWorkshopProfile(
    val displayName: String,
    val phone: String?,
    val about: String?,
    val address: String?,
    val showAvatar: Boolean,
    val avatarVersion: String?,
    val coverVersion: String? = null
)

internal data class OnlineWorkshopProfileDetails(
    val phone: String?,
    val about: String?,
    val address: String?,
    val showAvatar: Boolean
)

internal data class OnlineWorkshopProfileState(
    val data: OnlineWorkshopProfile? = null,
    val avatar: ByteArray? = null,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val cover: ByteArray? = null
)
