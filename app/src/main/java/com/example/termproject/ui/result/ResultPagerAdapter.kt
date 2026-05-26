package com.example.termproject.ui.result

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter

data class ResultPage(
    val title: String,
    val fragment: Fragment,
)

class ResultPagerAdapter(
    activity: FragmentActivity,
    private val pages: List<ResultPage>,
) : FragmentStateAdapter(activity) {
    override fun getItemCount(): Int = pages.size

    override fun createFragment(position: Int): Fragment = pages[position].fragment
}
