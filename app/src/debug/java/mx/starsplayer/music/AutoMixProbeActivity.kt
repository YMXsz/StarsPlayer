
package mx.starsplayer.music

import android.app.Activity
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.WindowManager
import android.widget.TextView
import kotlinx.coroutines.*
import kotlin.math.abs

/** Explicit shell-only test entry, compiled out of both production Releases. */
class AutoMixProbeActivity : Activity() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private lateinit var status: TextView
    private var owner: DevicePlayback?=null
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        if(!packageName.endsWith(".perftest")){finish();return}
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status=TextView(this).apply{textSize=18f;text="AutoMix foreground probe";setPadding(24,80,24,24)}
        setContentView(status)
        val outId=intent.getLongExtra("out",-1)
        val inId=intent.getLongExtra("incoming",-1)
        if(outId<0 || inId<0){finish();return}
        scope.launch{
            try{
                delay(400)
                val songs=withContext(Dispatchers.IO){readSongs(outId,inId)}
                val first=checkNotNull(songs.find{it.id==outId})
                val second=checkNotNull(songs.find{it.id==inId})
                report("Analyzing selected existing tracks")
                val a=analyzeMixTrack(this@AutoMixProbeActivity,first)
                val b=analyzeMixTrack(this@AutoMixProbeActivity,second)
                val plan=withContext(Dispatchers.Default){planSmartTransition(first,second,false,a,b)}
                report("Plan "+plan.kind+"/"+plan.technique+" start="+plan.startMs+" end="+plan.endMs+" speed="+plan.outgoingSpeed+"/"+plan.incomingSpeed)
                val playback=DevicePlayback.get(this@AutoMixProbeActivity);owner=playback
                playback.updateTransitionSettings(SongTransitionSettings(true,SongTransitionStyle.Automatic))
                playback.onMediaSnapshot(songs)
                playback.playQueue(PlaybackQueue().select(first,listOf(first,second)).copy(autoplay=false),false)
                withTimeout(12_000){while(!playback.prepared)delay(80)}
                val demo=intent.getBooleanExtra("demo",false)
                val original=playback.player
                val from=(plan.tempoRampStartMs-21_000L).coerceAtLeast(0)
                playback.seek(from)
                delay(300)
                if(demo){
                    startActivity(android.content.Intent(this@AutoMixProbeActivity,MainActivity::class.java))
                    report("Demo ready, waiting for playback")
                    withTimeout(90_000){while(!playback.isPlaying)delay(100)}
                }else playback.requestPlaying(true)
                report("Playing toward transition from "+from)
                var active=false
                var displayPublished=false
                withTimeout(65_000){
                    while(playback.player?.currentMediaItem?.mediaId!=second.id.toString()){
                        if(playback.smartMixActive){active=true}
                        if(!displayPublished && playback.queue.current?.id==second.id){
                            displayPublished=true
                            report("DISPLAY before physical item position="+playback.positionMs+" active="+playback.smartMixActive)
                        }
                        delay(50)
                    }
                }
                val same=playback.player===original
                val tag=playback.player?.currentMediaItem?.localConfiguration?.tag
                report("RESULT samePlayer="+same+" badge="+active+" sourcePosition="+playback.positionMs+" tag="+tag)
                if(demo){delay(10_000);return@launch}
                delay(500)
                playback.seek(500)
                withTimeout(10_000){while(playback.player?.isPlaying!=true)delay(50)}
                report("SEEK restored="+playback.positionMs+" playing="+playback.isPlaying)
                delay(1000)
            }catch(e:CancellationException){throw e}
            catch(e:Exception){report("FAIL "+e.javaClass.simpleName+": "+e.message);Log.e("StarsMixProbe","Foreground playback check failed",e)}
            finally{owner?.requestPlaying(false);owner?.stop();report("Probe finished");finish()}
        }
    }
    private fun report(message:String){
        Log.i("StarsMixProbe",message)
        status.append("\n"+message)
    }
    private fun readSongs(a:Long,b:Long):List<DeviceSong>{
        val m=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val cols=arrayOf("_id","title","artist","duration","album_id","album","date_added","genre")
        return contentResolver.query(m,cols,"_id IN (?,?)",arrayOf(a.toString(),b.toString()),null)?.use{c->
            buildList{while(c.moveToNext())add(DeviceSong(c.getLong(0),c.getString(1),listOf(c.getString(2).orEmpty()),
                c.getLong(3),c.getLong(4),c.getString(5).orEmpty(),c.getLong(6),c.getString(7).orEmpty()))}
        }.orEmpty()
    }
    override fun onDestroy(){
        scope.cancel()
        owner?.requestPlaying(false)
        super.onDestroy()
    }
}
