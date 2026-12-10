package com.example.voicebook.data

import com.example.voicebook.domain.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One immutable book analysis, private derived cache. Manual overrides are applied by repository. */
internal class ReadingAnalysisCache(private val file:File) {
    private var bookId:Long?=null
    private var value:AnalysisResult?=null
    @Synchronized fun get(id:Long,compute:()->AnalysisResult):AnalysisResult {
        if(bookId==id) value?.let { return it }
        val result=read(id) ?: compute().also { write(id,it) }
        bookId=id;value=result
        return result
    }
    private fun read(id:Long):AnalysisResult?=runCatching {
        if(!file.isFile || file.length()>48L*1024*1024) return null
        val root=JSONObject(file.readText(Charsets.UTF_8))
        if(root.getInt("version")!=1 || root.getLong("book")!=id) return null
        val s=root.getJSONArray("segments");val c=root.getJSONArray("characters")
        val segments=List(s.length()) { i -> val a=s.getJSONArray(i)
            TextSegment(i,a.getString(0),SegmentType.valueOf(a.getString(1)),if(a.isNull(2))null else a.getString(2),a.getDouble(3).toFloat(),a.getString(4))
        }
        val characters=List(c.length()) { i -> val a=c.getJSONArray(i);val evidence=a.getJSONArray(3)
            CharacterProfile(a.getString(0),Gender.valueOf(a.getString(1)),a.getDouble(2).toFloat(),List(evidence.length()){evidence.getString(it)})
        }
        AnalysisResult(segments,characters)
    }.getOrNull()
    private fun write(id:Long,result:AnalysisResult) {
        runCatching {
            if(result.segments.size>60000 || result.segments.sumOf { it.text.length.toLong() }>2_000_000L) return
            val segments=JSONArray();val characters=JSONArray()
            result.segments.forEach { s -> segments.put(JSONArray().put(s.text).put(s.type.name).put(s.speaker ?: JSONObject.NULL).put(s.confidence).put(s.evidence)) }
            result.characters.forEach { c -> characters.put(JSONArray().put(c.name).put(c.gender.name).put(c.confidence).put(JSONArray(c.evidence))) }
            val json=JSONObject().put("version",1).put("book",id).put("segments",segments).put("characters",characters).toString()
            if(json.length>16*1024*1024) return
            val partial=File(file.parentFile,file.name+".partial")
            partial.writeText(json,Charsets.UTF_8)
            partial.renameTo(file)
        } // Cache failure never blocks reading; the source book remains the authority.
    }
}
