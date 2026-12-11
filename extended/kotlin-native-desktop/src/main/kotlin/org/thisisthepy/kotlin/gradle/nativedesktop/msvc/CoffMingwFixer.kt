/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.thisisthepy.kotlin.gradle.nativedesktop.msvc

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Makes MinGW-built COFF objects mean the same thing to MSVC's linker, in place.
 *
 * Two MinGW conventions differ from MSVC's and both are rewritten:
 *
 * 1. Static constructors. MinGW puts them in `.ctors` and runs them from its own startup code.
 *    The MSVC runtime runs the pointers it finds in `.CRT$XCU`, so the section is renamed and
 *    given the flags MSVC gives that section. With any other flags the linker keeps the two
 *    groups apart and the runtime never runs the constructors in one of them. Every `.CRT$`
 *    section gets the flags, not only the constructors, because winpthread's TLS callbacks sit
 *    in `.CRT$XL*` with the same problem.
 * 2. Unwind data. For a function in COMDAT section `.text$NAME`, MinGW writes `.pdata$NAME` and
 *    `.xdata$NAME` as COMDATs of their own and its linker pairs them with the code by name.
 *    MSVC's linker follows the COFF rules instead, sees two sections nothing refers to and drops
 *    them, and an exception passing through the function is then unwound as if it were a leaf.
 *    Marking them associative to the code says that they live and die with it. The code is the
 *    section the `.pdata` entry's first relocation (the function's start) points into, and an
 *    `.xdata` goes with the code of the `.pdata` that points at it; the name is the fallback
 *    only. In a whole program built as one object, names repeat and the name alone pairs some
 *    unwind data with the wrong code, which MSVC's linker refuses ("invalid .pdata
 *    contributions").
 * 3. Shared unwind data. Functions that LLVM places in COMDAT sections named plain `.text` all
 *    get their unwind entries in one `.pdata$` (and one `.xdata$`), which MinGW's linker keeps
 *    whole. MSVC's linker cannot tie one COMDAT to many, so those sections stop being COMDATs:
 *    the shared unwind data and the code it covers, when that code is a COMDAT nothing may
 *    duplicate (selection "no duplicates"), become ordinary sections that are always linked.
 *
 * Both the ordinary COFF layout and the "big object" layout (32-bit section numbers, which
 * Kotlin/Native writes once an object has more sections than 16 bits can number) are handled.
 */
object CoffMingwFixer {
    data class Result(val constructorSections: Int, val associativeUnwindSections: Int, val sharedUnwindSections: Int = 0)

    private const val CRT_CHARACTERISTICS = 0x40400040
    private const val SELECT_NODUPLICATES = 1
    private const val SELECT_ASSOCIATIVE = 5
    private const val SCN_LNK_COMDAT = 0x1000
    private const val MACHINE_AMD64 = 0x8664

    private class Layout(
        /** Where the object starts: file offsets inside it (relocations, symbols) count from here. */
        val base: Int,
        val sectionTable: Int,
        val sectionCount: Int,
        val symbolTable: Int,
        val symbolCount: Int,
        val symbolSize: Int,
    )

    /** Rewrites the `.a` archive at [bytes] in place and says what was changed. */
    fun fixArchive(bytes: ByteArray): Result {
        require(bytes.size >= 8 && String(bytes, 0, 8, Charsets.ISO_8859_1) == "!<arch>\n") {
            "not a static library archive"
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 8
        var ctors = 0
        var associated = 0
        var shared = 0
        while (pos + 60 <= bytes.size) {
            val size = String(bytes, pos + 48, 10, Charsets.ISO_8859_1).trim().toIntOrNull() ?: break
            val body = pos + 60
            if (body + size <= bytes.size) {
                val result = patchObject(buf, body)
                ctors += result.constructorSections
                associated += result.associativeUnwindSections
                shared += result.sharedUnwindSections
            }
            pos = body + size + (size and 1)
        }
        return Result(ctors, associated, shared)
    }

    private fun layout(buf: ByteBuffer, base: Int): Layout? {
        if (base + 20 > buf.capacity()) return null
        val machine = buf.getShort(base).toInt() and 0xFFFF
        if (machine == MACHINE_AMD64) {
            val sections = buf.getShort(base + 2).toInt() and 0xFFFF
            val symPtr = buf.getInt(base + 8)
            val symCount = buf.getInt(base + 12)
            val optional = buf.getShort(base + 16).toInt() and 0xFFFF
            return Layout(base, base + 20 + optional, sections, base + symPtr, symCount, 18)
        }
        if (base + 56 > buf.capacity()) return null
        val sig1 = buf.getShort(base).toInt() and 0xFFFF
        val sig2 = buf.getShort(base + 2).toInt() and 0xFFFF
        val version = buf.getShort(base + 4).toInt() and 0xFFFF
        val bigMachine = buf.getShort(base + 6).toInt() and 0xFFFF
        if (sig1 == 0 && sig2 == 0xFFFF && version >= 2 && bigMachine == MACHINE_AMD64) {
            return Layout(base, base + 56, buf.getInt(base + 44), base + buf.getInt(base + 48), buf.getInt(base + 52), 20)
        }
        return null
    }

    private fun sectionName(buf: ByteBuffer, at: Int, stringTable: Int): String {
        val raw = ByteArray(8) { buf.get(at + it) }
        val end = raw.indexOf(0).let { if (it < 0) 8 else it }
        val name = String(raw, 0, end, Charsets.ISO_8859_1)
        val offset = when {
            name.startsWith("//") -> {
                val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
                name.drop(2).fold(0) { acc, c -> acc * 64 + alphabet.indexOf(c) }
            }
            name.startsWith("/") -> name.drop(1).toIntOrNull() ?: return name
            else -> return name
        }
        var e = stringTable + offset
        val sb = StringBuilder()
        while (e < buf.capacity() && buf.get(e).toInt() != 0) sb.append(buf.get(e++).toInt().toChar())
        return sb.toString()
    }

    private fun matches(buf: ByteBuffer, at: Int, text: String): Boolean {
        for (i in 0 until 8) {
            val want = if (i < text.length) text[i].code else 0
            if ((buf.get(at + i).toInt() and 0xFF) != want) return false
        }
        return true
    }

    private fun writeName(buf: ByteBuffer, at: Int, text: String) {
        for (i in 0 until 8) buf.put(at + i, (if (i < text.length) text[i].code else 0).toByte())
    }

    private fun patchObject(buf: ByteBuffer, base: Int): Result {
        val l = layout(buf, base) ?: return Result(0, 0)
        val big = l.symbolSize == 20
        val stringTable = l.symbolTable + l.symbolCount * l.symbolSize
        val names = ArrayList<String>(l.sectionCount)
        var ctors = 0
        for (i in 0 until l.sectionCount) {
            val at = l.sectionTable + i * 40
            if (matches(buf, at, ".ctors")) {
                writeName(buf, at, ".CRT\$XCU")
                ctors++
            }
            names += sectionName(buf, at, stringTable)
            if (names.last().startsWith(".CRT$")) buf.putInt(at + 36, CRT_CHARACTERISTICS)
        }
        val textIndex = HashMap<String, Int>()
        names.forEachIndexed { i, n -> if (n.startsWith(".text$")) textIndex[n.removePrefix(".text$")] = i + 1 }
        if ("" !in textIndex) names.indexOf(".text").let { if (it >= 0) textIndex[""] = it + 1 }
        val (codeOf, sharedUnwind) = unwindTargets(buf, l, names)
        var shared = 0
        if (sharedUnwind.isNotEmpty()) {
            val selection = comdatSelections(buf, l, names.size)
            for ((unwind, code) in sharedUnwind) {
                for (section in unwind) clearComdat(buf, l, section)
                for (section in code) if (selection[section] == SELECT_NODUPLICATES) clearComdat(buf, l, section)
                shared += unwind.size
            }
        }
        var associated = 0
        var i = 0
        while (i < l.symbolCount) {
            val at = l.symbolTable + i * l.symbolSize
            if (matches(buf, at, ".ctors")) writeName(buf, at, ".CRT\$XCU")
            val sectionNumber: Int
            val storage: Int
            val aux: Int
            if (big) {
                sectionNumber = buf.getInt(at + 12)
                storage = buf.get(at + 18).toInt() and 0xFF
                aux = buf.get(at + 19).toInt() and 0xFF
            } else {
                sectionNumber = smallSectionNumber(buf, at)
                storage = buf.get(at + 16).toInt() and 0xFF
                aux = buf.get(at + 17).toInt() and 0xFF
            }
            if (storage == 3 && aux != 0 && sectionNumber > 0 && sectionNumber <= names.size) {
                val name = names[sectionNumber - 1]
                for (prefix in listOf(".pdata$", ".xdata$")) {
                    if (!name.startsWith(prefix)) continue
                    val target = codeOf[sectionNumber] ?: textIndex[name.removePrefix(prefix)]
                    val characteristics = buf.getInt(l.sectionTable + (sectionNumber - 1) * 40 + 36)
                    if (target != null && (characteristics and SCN_LNK_COMDAT) != 0) {
                        val a = at + l.symbolSize
                        buf.putShort(a + 12, (target and 0xFFFF).toShort())
                        buf.put(a + 14, SELECT_ASSOCIATIVE.toByte())
                        if (big) buf.putShort(a + 16, (target ushr 16).toShort())
                        associated++
                    }
                }
            }
            i += 1 + aux
        }
        return Result(ctors, associated, shared)
    }

    private fun clearComdat(buf: ByteBuffer, l: Layout, section: Int) {
        val at = l.sectionTable + (section - 1) * 40 + 36
        buf.putInt(at, buf.getInt(at) and SCN_LNK_COMDAT.inv())
    }

    /** The COMDAT selection of each section that has one, from its section symbol's aux record. */
    private fun comdatSelections(buf: ByteBuffer, l: Layout, sections: Int): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        val big = l.symbolSize == 20
        var i = 0
        while (i < l.symbolCount) {
            val at = l.symbolTable + i * l.symbolSize
            val section = if (big) buf.getInt(at + 12) else smallSectionNumber(buf, at)
            val storage = buf.get(at + if (big) 18 else 16).toInt() and 0xFF
            val aux = buf.get(at + if (big) 19 else 17).toInt() and 0xFF
            if (storage == 3 && aux != 0 && section in 1..sections) out[section] = buf.get(at + l.symbolSize + 14).toInt() and 0xFF
            i += 1 + aux
        }
        return out
    }

    /** Section number of a symbol, by its index in the symbol table. */
    private fun symbolSection(buf: ByteBuffer, l: Layout, index: Int): Int {
        if (index < 0 || index >= l.symbolCount) return 0
        val at = l.symbolTable + index * l.symbolSize
        return if (l.symbolSize == 20) buf.getInt(at + 12) else smallSectionNumber(buf, at)
    }

    /**
     * The section number of the ordinary-layout symbol at [at]. The field is 16 bits and numbers
     * sections up to 0xFEFF, so it is read unsigned: an object with more than 32767 sections
     * (LLVM writes the big layout only past 65279) would otherwise have its upper sections read as
     * negative and left alone, and MSVC's linker then stops at them with LNK1143. Only 0xFF00 and
     * above are the special values (-1 absolute, -2 debug).
     */
    private fun smallSectionNumber(buf: ByteBuffer, at: Int): Int {
        val raw = buf.getShort(at + 12).toInt() and 0xFFFF
        return if (raw >= 0xFF00) raw.toShort().toInt() else raw
    }

    /** The relocations of section [section] (1-based), as (offset in the section, symbol index). */
    private fun relocations(buf: ByteBuffer, l: Layout, section: Int): List<Pair<Int, Int>> {
        val header = l.sectionTable + (section - 1) * 40
        val pointer = buf.getInt(header + 24)
        var count = buf.getShort(header + 32).toInt() and 0xFFFF
        val overflow = (buf.getInt(header + 36) and 0x01000000) != 0
        if (pointer == 0) return emptyList()
        var first = l.base + pointer
        if (overflow && count == 0xFFFF) {
            count = buf.getInt(first) - 1
            first += 10
        }
        if (first + count * 10 > buf.capacity()) return emptyList()
        return (0 until count).map { i ->
            val at = first + i * 10
            buf.getInt(at) to buf.getInt(at + 4)
        }
    }

    /**
     * For each `.pdata$` and `.xdata$` section, the code section it unwinds: what the first entry of
     * the `.pdata` points into, and for an `.xdata`, the code of a `.pdata` entry pointing at it.
     */
    private fun unwindTargets(
        buf: ByteBuffer,
        l: Layout,
        names: List<String>,
    ): Pair<Map<Int, Int>, List<Pair<Set<Int>, Set<Int>>>> {
        val targets = HashMap<Int, Int>()
        val shared = ArrayList<Pair<Set<Int>, Set<Int>>>()
        names.forEachIndexed { i, name ->
            if (!name.startsWith(".pdata$")) return@forEachIndexed
            val section = i + 1
            val relocations = relocations(buf, l, section)
            // Each entry is 12 bytes: the function's start, its end, its unwind information.
            val code = relocations.filter { it.first % 12 == 0 }.map { symbolSection(buf, l, it.second) }
                .filter { it in 1..names.size }.toSet()
            val unwind = relocations.filter { it.first % 12 == 8 }.map { symbolSection(buf, l, it.second) }
                .filter { it in 1..names.size && names[it - 1].startsWith(".xdata$") }.toSet()
            when (code.size) {
                0 -> return@forEachIndexed
                1 -> {
                    targets[section] = code.single()
                    unwind.forEach { targets[it] = code.single() }
                }
                else -> shared += (setOf(section) + unwind) to code
            }
        }
        return targets to shared
    }
}
