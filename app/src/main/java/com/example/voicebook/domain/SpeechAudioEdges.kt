package com.example.voicebook.domain

import kotlin.math.abs

/** Bound model-added edge silence only. Never removes pauses inside spoken content. */
fun trimSpeechEdges(samples: FloatArray, sampleRate: Int): FloatArray {
    require(sampleRate>0)
    val first=samples.indexOfFirst { abs(it)>.0008f }
    if(first<0) return samples.copyOf(minOf(samples.size,sampleRate*60/1000))
    val last=samples.indexOfLast { abs(it)>.0008f }
    val start=(first-sampleRate*40/1000).coerceAtLeast(0)
    val end=(last+1+sampleRate*120/1000).coerceAtMost(samples.size)
    if(start==0 && end==samples.size) return samples
    val result=samples.copyOfRange(start,end)
    val fade=minOf(sampleRate*3/1000,result.size/2)
    for(i in 0 until fade) {
        val gain=i.toFloat()/fade
        if(start>0) result[i]*=gain
        if(end<samples.size) result[result.lastIndex-i]*=gain
    }
    return result
}
