package mx.starsplayer.music

import kotlin.math.*

/** Independent, bounded music-structure analysis. Chroma is harmonic evidence,
 * not a vocal separator; ambiguous tonal/meter evidence remains unknown. */
internal data class MixMusicFeatures(
    val chroma: FloatArray,
    val tonalStrength: Float,
    val midFraction: Float,
    val spectralFlux: Float,
) {
    fun key(): MixMusicalKey? {
        if (chroma.size != 12 || tonalStrength < .12f || chroma.sum() <= 0f) return null
        val major = floatArrayOf(6.35f,2.23f,3.48f,2.33f,4.38f,4.09f,2.52f,5.19f,2.39f,3.66f,2.29f,2.88f)
        val minor = floatArrayOf(6.33f,2.68f,3.52f,5.38f,2.60f,3.53f,2.54f,4.75f,3.98f,2.69f,3.34f,3.17f)
        val avg = chroma.average()
        val norm = sqrt(chroma.sumOf { (it-avg)*(it-avg) })
        if (norm < 1e-8) return null
        val scores = (0 until 24).map { k ->
            val template = if(k<12) major else minor
            val mean = template.average()
            val d = sqrt(template.sumOf { (it-mean)*(it-mean) })
            val correlation = (0 until 12).sumOf { i -> (chroma[(i+k)%12]-avg)*(template[i]-mean) }/(norm*d)
            k to correlation
        }.sortedByDescending { it.second }
        val best=scores[0]
        if (best.second<.60 || best.second-scores[1].second<.035) return null
        return MixMusicalKey(best.first%12,best.first>=12)
    }
}

/** Bounded local descriptors, not a vocal map or source separator. A single
 * FFT pass supplies both the original whole-window evidence and 2-second
 * regions so the planner can evaluate the portion that will actually overlap. */
internal data class MixRegionFeatures(
    val startMs:Long,
    val endMs:Long,
    val features:MixMusicFeatures,
    val power:Double,
)

internal data class MixMusicalKey(val root: Int,val minor: Boolean) {
    fun compatible(other: MixMusicalKey): Boolean {
        val diff=Math.floorMod(other.root-root,12)
        return if(minor==other.minor) diff in setOf(0,5,7)
        else if(minor) diff==3 else diff==9
    }
}

/** Short-time FFT at ~11 kHz; analysis happens off the audio/UI threads.
 * Accumulate chroma and midband energy rather than persisting decoded samples. */
internal class MixSpectrumAnalysis(private val rate: Int) {
    private val n=2048
    private val window=FloatArray(n){ i -> (.5-.5*cos(2*PI*i/(n-1))).toFloat() }
    private val block=FloatArray(n)
    private val re=DoubleArray(n)
    private val im=DoubleArray(n)
    private val previous=DoubleArray(n/2)
    private val chroma=DoubleArray(12)
    private var used=0
    private var count=0
    private var total=0.0
    private var middle=0.0
    private var tonal=0.0
    private var flux=0.0
    private class Region {
        val chroma=DoubleArray(12)
        var total=0.0
        var middle=0.0
        var tonal=0.0
        var flux=0.0
        var count=0
    }
    private val regions=linkedMapOf<Long,Region>()
    private var blockStartMs=-1L
    fun accept(sample: Float,timeMs:Long=-1L) {
        if(used==0)blockStartMs=timeMs
        block[used++]=sample
        if (used<n) return
        used=0
        val region=if(blockStartMs>=0L && timeMs>=blockStartMs)
            regions.getOrPut(((blockStartMs+timeMs)/2/2000L)*2000L){Region()} else null
        for(i in 0 until n){re[i]=(block[i]*window[i]).toDouble(); im[i]=0.0}
        var j=0
        for(i in 1 until n){
            var bit=n shr 1
            while(j and bit != 0){j=j xor bit;bit=bit shr 1}
            j=j xor bit
            if(i<j){val v=re[i];re[i]=re[j];re[j]=v}
        }
        var len=2
        while(len<=n){
            val angle=-2*PI/len
            val cr=cos(angle);val ci=sin(angle)
            for(base in 0 until n step len){
                var wr=1.0;var wi=0.0
                for(k in 0 until len/2){
                    val a=base+k;val b=a+len/2
                    val rr=re[b]*wr-im[b]*wi
                    val ii=re[b]*wi+im[b]*wr
                    re[b]=re[a]-rr;im[b]=im[a]-ii
                    re[a]+=rr;im[a]+=ii
                    val next=wr*cr-wi*ci;wi=wr*ci+wi*cr;wr=next
                }
            }
            len*=2
        }
        for(i in 1 until n/2){re[i]=sqrt(re[i]*re[i]+im[i]*im[i])}
        var norm=0.0
        for(i in 1 until n/2){
            val hz=i.toDouble()*rate/n
            val amp=re[i]
            val power=amp*amp
            total+=power
            if(region!=null)region.total+=power
            if(hz in 350.0..3500.0){
                middle+=power
                if(region!=null)region.middle+=power
            }
            if(hz in 90.0..4000.0 && i<n/2-1 && amp>re[i-1] && amp>=re[i+1]) {
                val denominator=re[i-1]-2*amp+re[i+1]
                val delta=if(abs(denominator)>1e-9) (.5*(re[i-1]-re[i+1])/denominator).coerceIn(-.5,.5) else 0.0
                val pitch=69+12*ln((i+delta)*rate/n/440.0)/ln(2.0)
                val bin=pitch.roundToInt()
                val weight=power*(1-abs(pitch-bin)).coerceAtLeast(0.0)
                val note=Math.floorMod(bin,12)
                chroma[note]+=weight
                tonal+=weight
                if(region!=null){
                    region.chroma[note]+=weight
                    region.tonal+=weight
                }
            }
            norm+=amp
        }
        if(norm>1e-8){
            for(i in 1 until n/2){
                val normalized=re[i]/norm
                if(count>0){
                    val change=max(0.0,normalized-previous[i])
                    flux+=change
                    if(region!=null)region.flux+=change
                }
                previous[i]=normalized
            }
        }
        count++
        if(region!=null)region.count++
    }
    fun localFeatures():List<MixRegionFeatures> = regions.mapNotNull{(start,region)->
        if(region.count<3 || region.total<1e-9)null else {
            val sum=region.chroma.sum().coerceAtLeast(1e-9)
            MixRegionFeatures(start,start+2000L,
                MixMusicFeatures(FloatArray(12){(region.chroma[it]/sum).toFloat()},
                    (region.tonal/region.total).toFloat(),(region.middle/region.total).toFloat(),
                    (region.flux/region.count).toFloat()),region.total)
        }
    }
    fun finish(): MixMusicFeatures? {
        if(count<12 || total<1e-9) return null
        val sum=chroma.sum().coerceAtLeast(1e-9)
        return MixMusicFeatures(FloatArray(12){(chroma[it]/sum).toFloat()},
            (tonal/total).toFloat(),(middle/total).toFloat(),(flux/count).toFloat())
    }
}

internal enum class MixTechnique { BeatBlend, PhraseBlend, HarmonicBlend, BassSwap, FilterSweep, VocalHandoff, EnergyBridge, EchoOut }

/** Music-derived effects. No forced style or fabricated vocals; unknown features
 * select clean beat mixing. The actual renderer uses these same envelopes. */
internal fun chooseMixTechnique(a:MixSegment,b:MixSegment,outStart:Long,outEnd:Long,inStart:Long,inEnd:Long,beats:Long):MixTechnique {
    val x=a.features(outStart,outEnd)
    val y=b.features(inStart,inEnd)
    val outBass=a.bassShare(outStart,outEnd)
    val inBass=b.bassShare(inStart,inEnd)
    val keyA=x?.key()
    val keyB=y?.key()
    if(keyA!=null && keyB!=null && !keyA.compatible(keyB)) return MixTechnique.FilterSweep
    // Middle-band energy plus stable harmonic content is only a proxy for a
    // dense melodic/vocal passage. Shorten simultaneous mids rather than
    // pretending a source separation model has identified an actual singer.
    if(x!=null && y!=null && x.midFraction>.52f && y.midFraction>.52f &&
        x.tonalStrength>.32f && y.tonalStrength>.32f) return MixTechnique.VocalHandoff
    if(outBass>.40f && inBass>.40f && x!=null && y!=null) return MixTechnique.BassSwap
    if(keyA!=null && keyB!=null && keyA.compatible(keyB)) return MixTechnique.HarmonicBlend
    return if(beats>=16) MixTechnique.PhraseBlend else MixTechnique.BeatBlend
}

/** Low-band energy divided by broadband energy in the actual mix interval. */
internal fun MixSegment.bassShare(from:Long,to:Long):Float {
    val start=((from-startMs)/MixFrameMs).toInt().coerceIn(0,energy.size)
    val end=((to-startMs)/MixFrameMs).toInt().coerceIn(start,energy.size)
    var base=0.0;var low=0.0
    for(i in start until end){base+=energy[i]*energy[i];low+=bass[i]*bass[i]}
    return if(base>1e-9) sqrt(low/base).toFloat().coerceIn(0f,1f) else 0f
}

/** Score actual overlap envelopes, independently of genre/BPM. The bands
 * are proxies for masking; never interpret mid energy as identified vocals.
 * Both tracks must contribute real evidence before re-ranking candidates. */
internal fun mixWindowPenalty(a:MixSegment,b:MixSegment,plan:SmartTransitionPlan):Double{
    val steps=16
    val endA=plan.endMs
    val startB=plan.incomingMs
    val endB=plan.incomingEndMs
    val referenceA=a.mean(endA-8000L,endA).toDouble()
    val referenceB=b.mean(startB,startB+8000L).toDouble()
    val scale=max(.006,max(referenceA,referenceB))
    var previousA=0.0
    var previousB=0.0
    var previousMixed=0.0
    var loss=0.0
    for(i in 0 until steps){
        val progress=(i+.5f)/steps
        val af=plan.startMs+(plan.durationMs*i)/steps
        val at=plan.startMs+(plan.durationMs*(i+1))/steps
        val bf=startB+((endB-startB)*i)/steps
        val bt=startB+((endB-startB)*(i+1))/steps
        val xa=a.mean(af,at).toDouble()/scale
        val xb=b.mean(bf,bt).toDouble()/scale
        val (ga,gb)=styledMixGains(progress,plan.technique,plan.energyBalance,true)
        val ma=a.features(af,at)?.midFraction?.toDouble()?.coerceIn(0.0,1.0) ?: .45
        val mb=b.features(bf,bt)?.midFraction?.toDouble()?.coerceIn(0.0,1.0) ?: .45
        val ba=a.bassShare(af,at).toDouble().let{it*it}.coerceIn(0.0,1.0-ma)
        val bb=b.bassShare(bf,bt).toDouble().let{it*it}.coerceIn(0.0,1.0-mb)
        val ta=mixTone(plan.technique,progress,false)
        val tb=mixTone(plan.technique,progress,true)
        fun filtered(x:Double,mid:Double,low:Double,t:MixTone):Double=
            x*sqrt(low*t.low*t.low+mid*t.mid*t.mid+(1-low-mid)*t.high*t.high)
        val pa=ga*filtered(xa,ma,ba,ta)
        val pb=gb*filtered(xb,mb,bb,tb)
        val mixed=sqrt(pa*pa+pb*pb)
        val expected=((1-progress)*referenceA+progress*referenceB)/scale
        // Two quiet lanes at the crossover give an artificial hole. Mid and
        // bass overlap both contribute to masking; a simultaneous strong
        // attack is penalized only when both lanes are audible.
        val quietHole=max(0.0,.40*expected-mixed)
        val masking=min(ga*xa*sqrt(ma)*ta.mid,gb*xb*sqrt(mb)*tb.mid)+
            .55*min(ga*xa*sqrt(ba)*ta.low,gb*xb*sqrt(bb)*tb.low)
        val collision=if(i==0)0.0 else
            min(ga*max(0.0,xa-previousA),gb*max(0.0,xb-previousB))
        val roughness=if(i==0)0.0 else max(0.0,abs(mixed-previousMixed)-.32)
        val overlapWeight=4*progress*(1-progress)
        loss+=overlapWeight*(1.7*quietHole*quietHole+.40*masking+.65*collision+.22*roughness)
        previousA=xa;previousB=xb;previousMixed=mixed
    }
    return loss/steps
}

/** Keep a stable default when regional evidence is unavailable or the
 * estimated improvement is negligible. Do not select a fancy effect merely
 * because its name is a style. Echo is optional and pays a small complexity
 * cost when an equally smooth dry transition is available. */
internal fun selectMixWindow(a:MixSegment,b:MixSegment,candidates:List<SmartTransitionPlan>):SmartTransitionPlan?{
    val first=candidates.firstOrNull() ?: return null
    if(a.regions.isEmpty() || b.regions.isEmpty())return first
    fun cost(plan:SmartTransitionPlan):Double =
        mixWindowPenalty(a,b,plan)+.035*abs(plan.durationMs-first.durationMs)/first.durationMs+
        if(plan.technique==MixTechnique.EchoOut).025 else 0.0
    val baseline=cost(first)
    val best=candidates.minByOrNull{cost(it)} ?: return first
    return if(cost(best)+.015<baseline)best else first
}

internal data class MixTone(val low:Float=1f,val mid:Float=1f,val high:Float=1f)

internal fun mixTone(technique:MixTechnique,progress:Float,incoming:Boolean):MixTone {
    val p=progress.coerceIn(0f,1f)
    fun ease(x:Float):Float {val q=x.coerceIn(0f,1f);return q*q*(3-2*q)}
    return when(technique){
        MixTechnique.BassSwap -> MixTone(low=if(incoming) .12f+.88f*ease((p-.38f)/.24f) else 1f-.88f*ease((p-.38f)/.24f))
        MixTechnique.FilterSweep -> if(incoming) MixTone(low=.15f+.85f*ease(p/.75f)) else
            MixTone(mid=1f-.63f*ease((p-.25f)/.75f),high=1f-.88f*ease((p-.10f)/.90f))
        MixTechnique.VocalHandoff -> MixTone(mid=if(incoming) .25f+.75f*ease((p-.42f)/.25f) else 1f-.75f*ease((p-.22f)/.35f))
        MixTechnique.EnergyBridge -> if(incoming) MixTone(low=.26f+.74f*ease(p/.75f),mid=.67f+.33f*ease(p/.68f))
            else MixTone(low=1f-.65f*ease((p-.42f)/.58f),high=1f-.35f*ease((p-.55f)/.45f))
        MixTechnique.EchoOut -> if(incoming) MixTone(low=.45f+.55f*ease(p/.72f))
            else MixTone(high=1f-.18f*ease((p-(EchoHandoffProgress-.18f))/.18f))
        else -> MixTone()
    }
}

/** Complementary three-band crossover with continuous state, no vendor EQ or
 * AudioTrack settings changes. Unity reconstructs the exact original sample. */
internal class MixToneFilter(rate:Int,channels:Int) {
    private val low=DoubleArray(channels)
    private val mid=DoubleArray(channels)
    private val lowAlpha=1-exp(-2*PI*160/rate)
    private val midAlpha=1-exp(-2*PI*2500/rate)
    fun process(sample:Double,channel:Int,tone:MixTone):Double = process(sample,channel,tone.low,tone.mid,tone.high)
    fun process(sample:Double,channel:Int,lowGain:Float,midGain:Float,highGain:Float):Double {
        low[channel]+=(sample-low[channel])*lowAlpha
        mid[channel]+=(sample-mid[channel])*midAlpha
        return low[channel]*lowGain+(mid[channel]-low[channel])*midGain+(sample-mid[channel])*highGain
    }
}
/** A real delay-line send with a low-pass feedback loop. The final phrase handoff follows Yuma Crossmix EchoOut (one repeat interval, .45 feedback, then ringing tail). No beat grid or
 * external effect engine is required. Its wet tail is independent of dry gain;
 * the send fades before the tail, so repeated echoes decay naturally. */
internal class MixEchoOut(rate:Int,private val channels:Int,delayMs:Long=310L){
    private val frames=(rate*delayMs.coerceIn(250L,800L)/1000).toInt().coerceAtLeast(1)
    private val delay=DoubleArray(frames*channels)
    private val color=DoubleArray(channels)
    private val alpha=1-exp(-2*PI*3200/rate)
    private var position=0
    fun sample(input:Double,channel:Int,send:Float):Double{
        val at=position*channels+channel
        val delayed=delay[at]
        color[channel]+=(delayed-color[channel])*alpha
        delay[at]=input*send+color[channel]*.45
        return color[channel]
    }
    fun advance(){if(++position>=frames)position=0}
}
internal fun smoothMixAmount(value:Float):Float{
    val x=value.coerceIn(0f,1f);return x*x*(3-2*x)
}
/** Send the last repetition-length of dry audio into the echo. The dry
 * handover occurs first, and the wet tail rings on afterward. We use an
 * estimated beat interval when reliable, or a natural 380 ms delay otherwise.
 * Source: Yuma Crossmix EchoOut (GPL reference, independently implemented). */
internal const val EchoHandoffProgress=.62f
internal fun echoSend(progress:Float,intervalFraction:Float=.13f):Float{
    val interval=intervalFraction.coerceIn(.06f,.30f)
    return smoothMixAmount((progress-(EchoHandoffProgress-interval))/interval)*
        (1-smoothMixAmount((progress-EchoHandoffProgress)/.015f))
}
internal fun echoWet(progress:Float):Float=
    .38f*smoothMixAmount((progress-.35f)/.20f)*(1f-smoothMixAmount((progress-.78f)/.22f))

internal data class MixEnergyBalance(val outgoing:Float=1f,val incoming:Float=1f){
    fun adjust(gains:Pair<Float,Float>,p:Float):Pair<Float,Float>{
        val out=outgoing.coerceAtLeast(.0001f);val inc=incoming.coerceAtLeast(.0001f)
        val outMatch=(inc/out).coerceIn(.55f,1f)
        val inMatch=(out/inc).coerceIn(.55f,1f)
        val w=sin(PI*p.coerceIn(0f,1f)).toFloat()
        return gains.first*(1-(1-outMatch)*w) to gains.second*(1-(1-inMatch)*w)
    }
}

internal fun styledMixGains(p:Float,technique:MixTechnique,energy:MixEnergyBalance,reserve:Boolean):Pair<Float,Float>{
    val progress=p.coerceIn(0f,1f)
    if(technique==MixTechnique.EchoOut){
        // End dry audio ahead of the wet tail. Keep combined worst-case
        // headroom for correlated recordings and bounded echo feedback.
        val dry=1-smoothMixAmount((progress-(EchoHandoffProgress-.18f))/.18f)
        val next=smoothMixAmount((progress-(EchoHandoffProgress-.10f))/.30f)
        val headroom=max(1f,(dry+next)/(1-echoWet(progress)*1.82f).coerceAtLeast(.2f))
        return energy.adjust(dry/headroom to next/headroom,progress)
    }
    return energy.adjust(smartMixGains(progress,reserve),progress)
}