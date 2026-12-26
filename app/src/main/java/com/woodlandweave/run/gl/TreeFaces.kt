/*
 * Woodland Weave Run - TreeFaces.kt
 * The trees with the faces that shape something, and no others (5.3.0). Geo builds a tree on an even grid; which of its faces are left near by, in the distance
 * and in the shadow map was worked out beforehand (the tests' TreeBaker, resources/world/trees.bin). The corners that stay are Geo's own, to the last digit.
 */
package com.woodlandweave.run.gl

import java.io.DataInputStream
import java.util.zip.GZIPInputStream

object TreeFaces {
    const val SHAPES = TreeStand.SHAPES
    // names in the file: ten to a species' shape, the crowns after them
    fun body(species: Int, shape: Int, far: Boolean, round: Boolean = true) = (species * SHAPES + shape) * 10 + (if (far) 1 else 0) + (if (round) 0 else 3)
    /** The same for the shadow map, with its limbs (7.5.0): of [Geo.treeBody] without the fine surface, some hundred and fifty faces. */
    fun limbs(species: Int, shape: Int) = (species * SHAPES + shape) * 10 + 5
    fun crown(species: Int, fine: Boolean, far: Boolean) = 1000 + species * 10 + (if (far) 1 else 0) + (if (fine) 2 else 0)   // (fine: the Low tier's; the other near by has no entry, it stays whole)

    private class Entry(val corners: Int, val indices: Int, val faces: IntArray)
    private val table: Map<Int, Entry> by lazy {
        val m = HashMap<Int, Entry>()
        try {
            TreeFaces::class.java.getResourceAsStream("/world/trees.bin")?.let { f ->
                DataInputStream(GZIPInputStream(f).buffered()).use { d -> repeat(d.readInt()) { val k = d.readInt(); val c = d.readInt(); val i = d.readInt(); m[k] = Entry(c, i, IntArray(d.readInt()) { d.readUnsignedShort() }) } }
            }
        } catch (_: java.io.IOException) { m.clear() }
        m
    }

    /** [whole] without the faces that shape nothing; [whole] itself when the list was made for another shape of it (TreeBaker was not run again). */
    fun of(name: Int, whole: MeshData): MeshData {
        val e = table[name] ?: return whole
        return if (e.corners != whole.vertexCount || e.indices != whole.idx.size) whole else pick(whole, e.faces)
    }

    /** The mesh of the corners [faces] names, in the order it names them. */
    fun pick(m: MeshData, faces: IntArray): MeshData {
        val to = IntArray(m.vertexCount) { -1 }; var n = 0
        for (v in faces) if (to[v] < 0) to[v] = n++
        val r = MeshData(FloatArray(n * 3), FloatArray(n * 2), ShortArray(faces.size) { to[faces[it]].toShort() })
        for (v in to.indices) { val k = to[v]; if (k < 0) continue
            m.pos.copyInto(r.pos, k * 3, v * 3, v * 3 + 3); m.nor.copyInto(r.nor, k * 3, v * 3, v * 3 + 3); m.uv.copyInto(r.uv, k * 2, v * 2, v * 2 + 2) }
        return r
    }
}
