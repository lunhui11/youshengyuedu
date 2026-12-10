package com.example.voicebook.domain

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class ExternalOpenContractTest {
    @Test fun launcherAlsoRegistersExternalTxtViewAndShare() {
        val document=DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val filters=document.getElementsByTagName("intent-filter")
        val actions=mutableSetOf<String>()
        for(i in 0 until filters.length) {
            val children=filters.item(i).childNodes
            val names=mutableSetOf<String>();val types=mutableSetOf<String>();var defaultCategory=false
            for(j in 0 until children.length) {
                val node=children.item(j)
                val attrs=node.attributes?:continue
                if(node.nodeName=="action") names+=attrs.getNamedItem("android:name").nodeValue
                if(node.nodeName=="category"&&attrs.getNamedItem("android:name")?.nodeValue=="android.intent.category.DEFAULT") defaultCategory=true
                if(node.nodeName=="data") attrs.getNamedItem("android:mimeType")?.nodeValue?.let(types::add)
            }
            if(defaultCategory&&"text/plain" in types) actions+=names
        }
        assertTrue("TXT files must be discoverable in Android Open with", "android.intent.action.VIEW" in actions)
        assertTrue("TXT attachments must be discoverable in Android Share", "android.intent.action.SEND" in actions)
    }
}
