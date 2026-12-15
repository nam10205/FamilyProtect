package com.example.familyprotect.core

interface CallController {
    fun rejectRinging(): Boolean
    fun endActive(): Boolean
    fun callFamily(reason: String, phone: String? = null)
    fun cancelFamilyCall() {}
}
