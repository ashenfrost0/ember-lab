package lab.ember

import kotlin.math.*

const val rate=240000
const val bins=1024

fun tone(offset: Double): ByteArray {
    val block=ByteArray(bins*2)
    for (i in 0 until bins) {
        val phase=2*PI*offset*i/rate
        block[2*i]=(128+95*cos(phase)).roundToInt().toByte()
        block[2*i+1]=(128+95*sin(phase)).roundToInt().toByte()
    }
    return block
}

private fun Byte.unit()=((toInt() and 255)-127.5)/128
data class Spectrum(val db: List<Float>,val offset: Double,val hint: String)

fun spectrum(iq: ByteArray): Spectrum {
    require(iq.size>=2*bins)
    val re=DoubleArray(bins)
    val im=DoubleArray(bins)
    var weak=0
    var strong=0
    var positive=0
    var negative=0
    var lastI=0.0
    var lastQ=0.0
    for (i in 0 until bins) {
        val x=iq[2*i].unit()
        val y=iq[2*i+1].unit()
        val p=x*x+y*y
        if (p<0.005) weak++
        if (p>0.08) strong++
        val cross=lastI*y-lastQ*x
        if (cross>0.01) positive++
        if (cross< -0.01) negative++
        lastI=x
        lastQ=y
        val w=0.5-0.5*cos(2*PI*i/(bins-1))
        val index=Integer.reverse(i) ushr (32-Integer.numberOfTrailingZeros(bins))
        re[index]=x*w
        im[index]=y*w
    }
    var size=2
    while (size<=bins) {
        for (k in 0 until size/2) {
            val c=cos(2*PI*k/size)
            val s=-sin(2*PI*k/size)
            for (i in k until bins step size) {
                val j=i+size/2
                val r=c*re[j]-s*im[j]
                val q=s*re[j]+c*im[j]
                re[j]=re[i]-r
                im[j]=im[i]-q
                re[i]+=r
                im[i]+=q
            }
        }
        size*=2
    }
    val db=List(bins) {
        val k=(it+bins/2)%bins
        (20*log10(max(1e-6,hypot(re[k],im[k])*2/bins))).toFloat()
    }
    val peak=db.indices.maxBy { db[it] }
    val hint=when {
        weak>bins/5 && strong>bins/5 -> "Possible OOK"
        strong>bins*0.85 && positive>bins/4 && negative>bins/4 -> "Possible 2-FSK"
        else -> "Unclassified"
    }
    return Spectrum(db,(peak-bins/2)*rate.toDouble()/bins,hint)
}

class AudioDecoder {
    private var previousI=0.0
    private var previousQ=0.0
    private var dc=0.0
    fun decode(iq: ByteArray,fm: Boolean): ShortArray {
        require(iq.size%10==0)
        return ShortArray(iq.size/10) { sample ->
            var sum=0.0
            repeat(5) { part ->
                val i=sample*10+2*part
                val x=iq[i].unit()
                val y=iq[i+1].unit()
                val value=if (fm) atan2(previousI*y-previousQ*x,previousI*x+previousQ*y)/PI else hypot(x,y)
                previousI=x
                previousQ=y
                dc+=0.0005*(value-dc)
                sum+=value-dc
            }
            (sum*4500).toInt().coerceIn(-32767,32767).toShort()
        }
    }
}

fun java.io.DataOutputStream.tune(hz: Int) {
    require(hz in 1..1800000000)
    writeByte(2)
    writeInt(rate)
    writeByte(1)
    writeInt(hz)
    flush()
}
