package app.myr.extension

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Dependency-free Ed25519 signature verification (RFC 8032), used so the app can verify
 * repository indexes on Android API levels without platform Ed25519 support.
 */
object Ed25519 {
    private val TWO: BigInteger = BigInteger.valueOf(2)
    private val P: BigInteger = TWO.pow(255).subtract(BigInteger.valueOf(19))
    private val L: BigInteger = TWO.pow(252)
        .add(BigInteger("27742317777372353535851937790883648493"))
    private val D: BigInteger = BigInteger.valueOf(-121665)
        .multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P)
    private val I: BigInteger = TWO.modPow(P.subtract(BigInteger.ONE).divide(BigInteger.valueOf(4)), P)
    private val BASE_X: BigInteger = BigInteger("15112221349535400772501151409588531511454012693041857206046113283949847762202")
    private val BASE_Y: BigInteger = BigInteger("46316835694926478169428394003475163141307993866256225615783033603165251855960")

    private data class Point(val x: BigInteger, val y: BigInteger)

    private val BASE = Point(BASE_X, BASE_Y)
    private val IDENTITY = Point(BigInteger.ZERO, BigInteger.ONE)

    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != 32 || signature.size != 64) return false
        val a = decodePoint(publicKey) ?: return false
        val r = decodePoint(signature.copyOfRange(0, 32)) ?: return false
        val s = fromLittleEndian(signature.copyOfRange(32, 64))
        if (s >= L) return false
        val h = fromLittleEndian(
            MessageDigest.getInstance("SHA-512").digest(signature.copyOfRange(0, 32) + publicKey + message)
        ).mod(L)
        val left = scalarMultiply(BASE, s)
        val right = addPoints(r, scalarMultiply(a, h)) ?: return false
        return encodePoint(left).contentEquals(encodePoint(right))
    }

    private fun addPoints(p: Point, q: Point): Point? {
        val p1 = D.multiply(p.x).mod(P).multiply(q.x).mod(P).multiply(p.y).mod(P).multiply(q.y).mod(P)
        val denomX = BigInteger.ONE.add(p1).mod(P)
        val denomY = BigInteger.ONE.subtract(p1).mod(P)
        if (denomX == BigInteger.ZERO || denomY == BigInteger.ZERO) return null
        val x = p.x.multiply(q.y).add(q.x.multiply(p.y)).mod(P).multiply(denomX.modInverse(P)).mod(P)
        val y = p.y.multiply(q.y).add(p.x.multiply(q.x)).mod(P).multiply(denomY.modInverse(P)).mod(P)
        return Point(x, y)
    }

    private fun scalarMultiply(point: Point, scalar: BigInteger): Point {
        var result = IDENTITY
        var addend = point
        var k = scalar
        while (k > BigInteger.ZERO) {
            if (k.testBit(0)) addPoints(result, addend)?.let { result = it }
            addend = addPoints(addend, addend) ?: addend
            k = k.shiftRight(1)
        }
        return result
    }

    private fun decodePoint(encoded: ByteArray): Point? {
        if (encoded.size != 32) return null
        var copy = encoded.copyOf()
        val xSign = (copy[31].toInt() ushr 7) and 1
        copy[31] = (copy[31].toInt() and 0x7F).toByte()
        val y = fromLittleEndian(copy)
        if (y >= P) return null
        val y2 = y.multiply(y).mod(P)
        val u = y2.subtract(BigInteger.ONE).mod(P)
        val v = D.multiply(y2).add(BigInteger.ONE).mod(P)
        val v3 = v.pow(3).mod(P)
        val v7 = v3.multiply(v3).mod(P).multiply(v).mod(P)
        val root = u.multiply(v3).mod(P)
            .multiply(u.multiply(v7).mod(P).modPow(P.subtract(BigInteger.valueOf(5)).divide(BigInteger.valueOf(8)), P))
            .mod(P)
        var x: BigInteger
        val vx2 = v.multiply(root).mod(P).multiply(root).mod(P)
        if (vx2 == u) {
            x = root
        } else if (vx2 == P.subtract(u).mod(P)) {
            x = root.multiply(I).mod(P)
        } else {
            return null
        }
        if (x == BigInteger.ZERO && xSign == 1) return null
        if (x.testBit(0) != (xSign == 1)) x = P.subtract(x).mod(P)
        return Point(x, y)
    }

    private fun encodePoint(point: Point): ByteArray {
        val yBytes = toLittleEndian(point.y.mod(P), 32)
        if (point.x.testBit(0)) {
            yBytes[31] = (yBytes[31].toInt() or 0x80).toByte()
        }
        return yBytes
    }

    private fun fromLittleEndian(bytes: ByteArray): BigInteger =
        BigInteger(1, bytes.reversedArray())

    private fun toLittleEndian(value: BigInteger, length: Int): ByteArray {
        val bigEndian = value.toByteArray()
        val out = ByteArray(length)
        for (i in 0 until length) {
            val source = bigEndian.size - 1 - i
            out[i] = if (source >= 0) bigEndian[source] else 0
        }
        return out
    }
}
