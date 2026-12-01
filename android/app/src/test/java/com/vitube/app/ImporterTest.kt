package com.vitube.app

import com.vitube.app.data.Importer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ImporterTest {
    private val id1 = "UCsXVk37bltHxD1rDPwtNM8Q"
    private val id2 = "UCBJycsmduvYEL83R_U4JriQ"

    @Test fun takeoutCsv() {
        val r = Importer.parseText("subscriptions.csv", "Channel Id,Channel Url,Channel Title\n$id1,http://www.youtube.com/channel/$id1,Kurzgesagt\n$id2,x,\"Marques, B\"\n")
        assertEquals(2, r.subscriptions.size)
        assertEquals("Marques, B", r.subscriptions[1].name)
    }

    @Test fun newPipeSkipsOtherServices() {
        val r = Importer.parseText("np.json", """{"app_version":"0.26","subscriptions":[{"service_id":0,"url":"https://www.youtube.com/channel/$id1","name":"A"},{"service_id":1,"url":"https://soundcloud.com/x","name":"B"}]}""")
        assertEquals("NewPipe", r.kind)
        assertEquals(1, r.subscriptions.size)
    }

    @Test fun invidious() {
        val r = Importer.parseText("inv.json", """{"subscriptions":["$id1","$id2"],"watch_history":["dQw4w9WgXcQ"],"playlists":[{"title":"Mix","videos":["dQw4w9WgXcQ"]}]}""")
        assertEquals("Invidious", r.kind)
        assertEquals(2, r.subscriptions.size)
        assertEquals(1, r.history.size)
        assertEquals(1, r.playlists.size)
    }

    @Test fun opml() {
        val r = Importer.parseText("s.opml", """<?xml version="1.0"?><opml><body><outline text="K &amp; G" type="rss" xmlUrl="https://www.youtube.com/feeds/videos.xml?channel_id=$id1"/></body></opml>""")
        assertEquals("K & G", r.subscriptions.single().name)
    }

    @Test fun freeTube() {
        val r = Importer.parseText("profiles.db", "{\"name\":\"All\",\"subscriptions\":[{\"id\":\"$id1\",\"name\":\"A\"}],\"_id\":\"allChannels\"}\n{\"name\":\"B\",\"subscriptions\":[{\"id\":\"$id2\",\"name\":\"B\"}]}\n")
        assertEquals(2, r.subscriptions.size)
    }

    @Test fun plainText() {
        val r = Importer.parseText("p.txt", "https://www.youtube.com/channel/$id1\n@veritasium\n$id2")
        assertEquals(2, r.subscriptions.size)
        assertEquals(listOf("@veritasium"), r.unresolved)
    }

    @Test fun takeoutZip() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
            put("Takeout/YouTube and YouTube Music/subscriptions/subscriptions.csv", "Channel Id,Channel Url,Channel Title\n$id1,http://www.youtube.com/channel/$id1,A\n")
            put("Takeout/YouTube and YouTube Music/channels/channel.csv", "Channel ID\n$id2\n")
            put("Takeout/YouTube and YouTube Music/playlists/Watch later-videos.csv", "Video ID,Playlist Video Creation Timestamp\ndQw4w9WgXcQ,2024-01-01T00:00:00+00:00\n")
            put("Takeout/YouTube and YouTube Music/history/watch-history.json", """[{"title":"Watched X","titleUrl":"https://www.youtube.com/watch?v=dQw4w9WgXcQ","time":"2024-01-01T00:00:00Z"}]""")
        }
        val r = Importer.parse("takeout.zip", out.toByteArray())
        assertEquals(1, r.subscriptions.size)
        assertEquals(listOf("dQw4w9WgXcQ"), r.watchLater)
        assertEquals("X", r.history.single().video.title)
    }

    @Test fun viTubeBackupRoundTrip() {
        val r = Importer.parseText("b.json", """{"app":"ViTube","subscriptions":[{"id":"$id1","name":"A"}]}""")
        assertNotNull(r.backup)
        assertEquals(1, r.subscriptions.size)
    }

    @Test fun takeoutZipInAnotherLanguage() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
            put("Takeout/YouTube y YouTube Music/suscripciones/suscripciones.csv", "ID del canal,URL del canal,Título del canal\n$id1,http://www.youtube.com/channel/$id1,Canal A\n")
            put("Takeout/YouTube y YouTube Music/canal/canal.csv", "ID del canal,Título del canal (original),Visibilidad del canal,Otra\n$id2,Mi canal,Público,x\n")
            put("Takeout/YouTube y YouTube Music/listas de reproducción/Ver más tarde-vídeos.csv", "ID del vídeo,Marca de tiempo\ndQw4w9WgXcQ,2024-01-01T00:00:00+00:00\n")
            put("Takeout/YouTube y YouTube Music/listas de reproducción/Videos que me gustan-vídeos.csv", "ID del vídeo,Marca de tiempo\n9bZkp7q19f0,2024-01-01T00:00:00+00:00\n")
            put("Takeout/YouTube y YouTube Music/listas de reproducción/Viaje-vídeos.csv", "ID del vídeo,Marca de tiempo\nkJQP7kiw5Fk,2024-01-01T00:00:00+00:00\n")
            put("Takeout/YouTube y YouTube Music/biblioteca de música/canciones.csv", "Video ID,Song Title,Album Title,Artist Name 1\nOPf0YbXqDm0,Uptown Funk,Uptown,Mark Ronson\n")
            put("Takeout/YouTube y YouTube Music/metadatos de vídeos/vídeos.csv", "ID del vídeo,Duración,Idioma,Categoría,Título\nabcdefghijk,1000,es,22,Mi vídeo\n")
        }
        val r = Importer.parse("takeout-es.zip", out.toByteArray())
        assertEquals("only the real subscriptions file counts", listOf(id1), r.subscriptions.map { it.id })
        assertEquals(listOf("dQw4w9WgXcQ"), r.watchLater)
        assertEquals(listOf("9bZkp7q19f0"), r.liked)
        val names = r.playlists.map { it.title }.sorted()
        assertEquals(listOf("Viaje", "YouTube Music library"), names)
        assertEquals("Uptown Funk", r.playlists.first { it.title == "YouTube Music library" }.videos.single().title)
    }
}
