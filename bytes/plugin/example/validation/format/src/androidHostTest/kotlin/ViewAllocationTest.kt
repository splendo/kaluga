/*
 Copyright 2026 Splendo Consulting B.V. The Netherlands

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

      http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.

 */

package com.splendo.kaluga.bytes.example.format

import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What generated views allocate per call; run by the `androidHostAllocationTest` task, see [Allocations].
 *
 * Getters of primitives, flags, enums and nullable numbers, of read-only and writing views alike, setters that rewrite
 * in place and `asView()` allocate nothing. Getters
 * that return an object (a string, a list, a nested view) and `toData` allocate the same for a frame alone in its array
 * as for the same frame at the start of a large array, so nothing copies the rest of the array.
 */
class ViewAllocationTest {

    private val padding = ByteArray(64 * 1024)

    private var int = 0
    private var long = 0L
    private var double = 0.0
    private var boolean = false
    private var any: Any? = null

    // Every measurement is reported before a test fails on any of them.
    private val problems = mutableListOf<String>()

    @AfterTest
    fun reportProblems() {
        assertEquals(emptyList(), problems)
    }

    private fun assertNone(name: String, block: () -> Unit) {
        val perCall = Allocations.perCall(block = block)
        println("allocation $name: $perCall bytes per call")
        if (perCall >= 1.0) problems += "$name allocates $perCall bytes per call"
    }

    private fun assertBounded(name: String, bound: Int, small: () -> Unit, large: () -> Unit) {
        val inSmall = Allocations.perCall(block = small)
        val inLarge = Allocations.perCall(block = large)
        println("allocation $name: $inSmall bytes per call alone, $inLarge at the start of a large array")
        if (abs(inSmall - inLarge) >= 1.0) problems += "$name allocates $inSmall bytes per call alone but $inLarge at the start of a large array"
        if (inLarge > bound) problems += "$name allocates $inLarge bytes per call, more than $bound"
    }

    private fun assertBoxed(name: String, box: Int, block: () -> Unit) {
        val perCall = Allocations.perCall(block = block)
        println("allocation $name: $perCall bytes per call")
        if (abs(perCall - box) >= 1.0) problems += "$name allocates $perCall bytes per call, not the $box of its box"
    }

    private fun padded(bytes: ByteArray): ByteArray = bytes + padding

    // A String of a few characters, its array, the StringBuilder it is decoded into with its array, and the iterator
    // over the bytes: measured at 128, bounded with room for another array size or JVM.
    private val shortString = 192

    // An Integer with compressed class pointers; a nullable number is boxed as any Int? is.
    private val integerBox = 16

    // A kotlin.UShort and a kotlin.ULong boxed as UShort? and ULong? are, like an Integer: a header and the number.
    private val ushortBox = 16
    private val longBox = 24

    @Test
    fun readsAndWritesAHeartRateMeasurementInPlace() {
        val view = MutableEncodeHeartRateFixturesHeartRateView(300, true, false, 1000, listOf(RRInterval(0.5), RRInterval(1.0)))
        val large = EncodeHeartRateFixturesHeartRateView.wrapRange(padded(view.bytes), 0, view.bytes.size) as EncodeHeartRateFixturesHeartRateSlice
        assertNone("heart rate of several sizes") { int = view.heartRate }
        assertNone("flag") { boolean = view.contactDetected }
        assertBoxed("nullable number outside the Integer cache", integerBox) { int = view.energyExpended ?: 0 }
        assertNone("flag setter") { view.contactSupported = !boolean }
        assertBounded("list", 128, { any = view.rrIntervals }, { any = large.rrIntervals })
        assertBounded("list item", 160, { double = view.rrIntervals[1].seconds }, { double = large.rrIntervals[1].seconds })
        assertBounded("toData", 512, { any = view.toData() }, { any = large.toData() })
    }

    @Test
    fun readsAReadOnlyViewAndSharesAWritingOneInPlace() {
        val view = EncodeHeartRateFixturesHeartRateView(300, true, false, 1000, emptyList())
        assertNone("read-only heart rate") { int = view.heartRate }
        assertNone("read-only flag") { boolean = view.contactDetected }
        val packet = ReservedBytesAfterFixturesPacketView(1, 2)
        assertNone("read-only static number") { int = packet.b }
        val reading = EncodeEnumInFlagsFixturesReadingView(SensorContact.Detected, 5)
        assertNone("read-only flag enum") { any = reading.contact }
        val mutable = packet.toMutable()
        assertNone("asView") { int = mutable.asView().b }
        val mutableView = view.toMutable()
        assertNone("asView flag") { boolean = mutableView.asView().contactDetected }
    }

    @Test
    fun readsAndWritesStaticFieldsInPlace() {
        val packet = MutableReservedBytesAfterFixturesPacketView(1, 2)
        assertNone("static number") { int = packet.b }
        assertNone("static number setter") { packet.b = int + 1 }
        val holder = MutableEncodeEnumFieldFixturesHolderView(SomeEnum.B)
        assertNone("enum") { any = holder.value }
        assertNone("enum setter") { holder.value = SomeEnum.A }
        val reading = MutableEncodeEnumInFlagsFixturesReadingView(SensorContact.Detected, 5)
        assertNone("flag enum") { any = reading.contact }
        assertNone("flag enum setter") { reading.contact = SensorContact.NotDetected }
        val connection = MutableOpenEnumFixturesConnectionView(OpenEnumFixtures.Profile.Native, OpenEnumFixtures.Command.Start, 1u, null)
        assertNone("open enum") { any = connection.profile }
        assertNone("open enum setter") { connection.profile = OpenEnumFixtures.Profile.Legacy }
        assertNone("open enum of two bytes") { any = connection.command }
        val handWritten = MutableHandWrittenOptionFixturesConnectionView(HandWrittenOptionFixtures.Profile.Native, HandWrittenOptionFixtures.Command.Start, 1u, null)
        assertNone("hand-written option") { any = handWritten.profile }
        assertNone("hand-written option setter") { handWritten.profile = HandWrittenOptionFixtures.Profile.Legacy }
        val machine = HandWrittenOptionFixturesMachineView.wrap(byteArrayOf(0x01, 0x01, 0x02, 0x01, 0x00))
        assertNone("hand-written option of a sealed layout with fields") { any = machine.mode }
        assertNone("nullable hand-written option of a sealed layout with fields") { any = machine.next }
        val session = MutableOpenEnumFixturesSessionView(OpenEnumFixturesModeRunningData, 1u)
        assertNone("open enum of a sealed layout") { any = session.mode }
        assertNone("open enum of a sealed layout setter") { session.mode = OpenEnumFixturesModeIdleData }
        val word = MutableOtherFlagsFixturesReadingOptionsView(kelvin = true, calibrated = false, other = 0x80u)
        assertNone("named bit of a word") { boolean = word.kelvin }
        assertNone("other flags of a word") { int = word.other.toInt() }
        assertNone("other flags setter") { word.other = 0x40u }
        val measurement = MutableOtherFlagsFixturesMeasurementView(active = true, note = 0x11u, level = 0x1234, other = 0x00E0u, readings = listOf(1u), tail = 0u)
        assertNone("other flags beside a count") { int = measurement.other.toInt() }
        assertNone("other flags setter beside a count") { measurement.other = 0x0020u }
    }

    @Test
    fun readsNumbersOfSeveralSizesInPlace() {
        val data = EncodeIntegerFixturesContainerData(
            defaultLength = 1,
            `8bit` = 2,
            `16bit` = 3,
            `24bit` = 4,
            `32bit` = 5,
            `64bit` = 6u,
            scalar = 7,
            medFloat16 = 8,
            medFloat32 = 9,
            variableSizeLowRange = 70_000,
            variableSizeHighRange = 70_000,
            unsigned = 10u,
            mostSignificant = 11,
            nullable = 12,
            nullableVariableSizing = 13,
            inlineValue = NumberValueContainer(14),
            nullableInlineValue = NumberValueContainer(15),
            inlineUnsignedValue = NumberValueContainer(16u),
            nullableInlineUnsignedValue = null,
        )
        val view = EncodeIntegerFixturesContainerView.encode(data)
        assertNone("scalar") { int = view.scalar }
        assertNone("MedFloat") { int = view.medFloat32 }
        assertNone("number of several sizes after others") { int = view.variableSizeHighRange }
        assertNone("nullable number of several sizes in the Integer cache") { int = view.nullableVariableSizing ?: 0 }
        assertNone("number after numbers of several sizes") { int = view.mostSignificant }
    }

    @Test
    fun readsATrailingTailInPlace() {
        val full = TrailingFixturesStatusView(true, 300, null, 0x0304u, 0x0506u, 5)
        val tailless = TrailingFixturesStatusView(full.bytes.copyOf(5))
        val large = TrailingFixturesStatusView.wrapRange(padded(full.bytes), 0, full.bytes.size) as TrailingFixtures.Status
        assertNone("absent trailing number") { int = tailless.serviceVersion?.toInt() ?: 0 }
        assertNone("absent trailing number after an absent one") { int = tailless.uptime ?: 0 }
        assertNone("number before an absent tail") { int = tailless.voltage.toInt() }
        assertNone("trailing number in the Integer cache") { int = full.uptime ?: 0 }
        assertBoxed("trailing UShort", ushortBox) { int = full.serviceVersion?.toInt() ?: 0 }
        assertBoxed("trailing UShort of a slice", ushortBox) { int = large.serviceVersion?.toInt() ?: 0 }
        val outside = TrailingFixturesStatusView(true, 300, null, 0x0304u, 0x0506u, 70000)
        assertBoxed("trailing number outside the Integer cache", integerBox) { int = outside.uptime ?: 0 }

        val infos = TrailingFixturesInfosView.encode(
            TrailingFixturesInfosData(2, listOf(TrailingFixturesInfoDeviceData(7u, null, null), TrailingFixturesInfoDeviceData(8u, 0x1122334455667788u, 0x0A0Bu))),
        )
        val olderDevice = infos.infos[0] as TrailingFixtures.Info.Device
        val newerDevice = infos.infos[1] as TrailingFixtures.Info.Device
        assertNone("absent trailing number of a record") { long = olderDevice.serial?.toLong() ?: 0L }
        assertBoxed("trailing ULong of a record", longBox) { long = newerDevice.serial?.toLong() ?: 0L }
    }

    @Test
    fun readsRecordsInPlace() {
        val readings = listOf(
            RecordFixturesReadingTemperatureData(1000, -5),
            RecordFixturesReadingOtherData(300, 0x99u, byteArrayOf(1, 2, 3)),
            RecordFixturesReadingNoteData(0, "hi"),
        )
        val chunk = RecordFixturesChunkView.encode(RecordFixturesChunkData(1u, true, 256u, readings))
        val large = RecordFixturesChunkView.wrapRange(padded(chunk.bytes), 0, chunk.bytes.size) as RecordFixtures.Chunk
        val bytes = chunk.bytes
        assertNone("record end") { int = RecordFixturesReadingFrame.end(bytes, 5) }
        assertNone("record value bounds") { int = RecordFixturesReadingFrame.valueEnd(bytes, 5) - RecordFixturesReadingFrame.valueStart(bytes, 5) }
        assertBounded(
            "record list item",
            160,
            { int = (chunk.readings[2] as RecordFixtures.Reading.Note).step },
            { int = (large.readings[2] as RecordFixtures.Reading.Note).step },
        )
        assertBounded(
            "unknown record list item",
            160,
            { int = (chunk.readings[1] as RecordFixtures.Reading.Other).step },
            { int = (large.readings[1] as RecordFixtures.Reading.Other).step },
        )
        // A record's value held apart from its type: viewed as a list item is, without the list.
        val value = RecordFixturesReadingFrame.valueStart(bytes, 5)
        val valueEnd = RecordFixturesReadingFrame.valueEnd(bytes, 5)
        val largeBytes = padded(bytes)
        assertBounded(
            "record value",
            48,
            { int = (RecordFixturesReadingFrame.wrapValue(0x20u, bytes, value, valueEnd) as RecordFixtures.Reading.Temperature).step },
            { int = (RecordFixturesReadingFrame.wrapValue(0x20u, largeBytes, value, valueEnd) as RecordFixtures.Reading.Temperature).step },
        )
        assertBounded(
            "unknown record value",
            48,
            { int = (RecordFixturesReadingFrame.wrapValue(0x77u, bytes, value, valueEnd) as RecordFixtures.Reading.Other).step },
            { int = (RecordFixturesReadingFrame.wrapValue(0x77u, largeBytes, value, valueEnd) as RecordFixtures.Reading.Other).step },
        )
        val target = ByteArray(64)
        assertNone("record write") { int = RecordFixturesReadingFrame.writeRecord(target, 0, 0x77u, bytes, value, valueEnd) }
        assertNone("record size") { int = RecordFixturesReadingFrame.recordSize(valueEnd - value) }
        val followed = RecordFixturesFollowedView.encode(RecordFixturesFollowedData(readings[0], null, 7))
        val largeFollowed = RecordFixturesFollowedView.wrapRange(padded(followed.bytes), 0, followed.bytes.size) as RecordFixtures.Followed
        assertNone("number after a record") { int = followed.after.toInt() }
        assertBounded(
            "record property",
            48,
            { int = (followed.reading as RecordFixtures.Reading.Temperature).celsius.toInt() },
            { int = (largeFollowed.reading as RecordFixtures.Reading.Temperature).celsius.toInt() },
        )
    }

    @Test
    fun readsDeltaCodedListsInPlace() {
        val samples = List(50) { (it * 3 - 60).toShort() }
        val view = DeltaCodedFixturesWaveformView.encode(DeltaCodedFixturesWaveformData(samples))
        val large = DeltaCodedFixturesWaveformView.wrapRange(padded(view.bytes), 0, view.bytes.size) as DeltaCodedFixturesWaveformSlice
        assertBounded("delta-coded list", 48, { any = view.samples }, { any = large.samples })
        val list = view.samples
        val array = ShortArray(list.size)
        assertNone("delta-coded size") { int = list.size }
        assertNone("delta-coded forEachShort") {
            var sum = 0
            list.forEachShort { sum += it }
            int = sum
        }
        assertNone("delta-coded copyInto") { list.copyInto(array) }
        val times = DeltaCodedFixturesTimestampsView.encode(DeltaCodedFixturesTimestampsData(List(50) { 4_000_000_000L + it * 30 })).times
        assertNone("delta-coded forEachLong") {
            var sum = 0L
            times.forEachLong { sum += it }
            long = sum
        }

        val stream = DeltaCodedFixturesStreamView.encode(
            DeltaCodedFixturesStreamData(1u, listOf(DeltaCodedFixturesPacketBatteryData(5u), DeltaCodedFixturesPacketDeltaData(samples))),
        )
        val largeStream = DeltaCodedFixturesStreamView.wrapRange(padded(stream.bytes), 0, stream.bytes.size) as DeltaCodedFixtures.Stream
        assertBounded(
            "delta-coded list of a record",
            224,
            { int = (stream.packets[1] as DeltaCodedFixtures.Packet.Delta).samples.size },
            { int = (largeStream.packets[1] as DeltaCodedFixtures.Packet.Delta).samples.size },
        )
    }

    @Test
    fun updatesChecksumsInPlace() {
        val view = MutableEncodeWithChecksumFixturesWithChecksumView(5, "hello")
        assertNone("checksummed setter") { view.index = int++ }
        assertNone("checksum check") { boolean = view.isChecksumValid() }
    }

    @Test
    fun readsStringsNestedLayoutsAndCollectionsWithoutCopyingTheArray() {
        val strings = EncodeStringFixturesContainerView.encode(
            EncodeStringFixturesContainerData("hello", "héllo", "hello", "hello", null, "hi", "hello", "hello", "rest"),
        )
        val largeStrings = EncodeStringFixturesContainerView.wrapRange(padded(strings.bytes), 0, strings.bytes.size)
        assertBounded("string", shortString, { any = strings.default }, { any = largeStrings.default })
        assertBounded("string after strings", shortString, { any = strings.lengthPrefix }, { any = largeStrings.lengthPrefix })

        val outer = ByteOrderExcludeStructureNestedInsideLsbParentAllowedFixturesOuterView(ByteOrderExcludeStructureNestedInsideLsbParentAllowedFixturesBigEndianFieldsData(0x1234))
        val largeOuter = ByteOrderExcludeStructureNestedInsideLsbParentAllowedFixturesOuterView.wrapRange(padded(outer.bytes), 0, outer.bytes.size)
        assertBounded("nested layout", 48, { int = outer.inner.value }, { int = largeOuter.inner.value })

        val item = EncodeListFixturesItemData(1, 2, 3)
        val items = listOf(item, item, item)
        val lists = EncodeListFixturesListContainerView(items, items, items, items, items, items, items)
        val largeLists = EncodeListFixturesListContainerView.wrapRange(padded(lists.bytes), 0, lists.bytes.size)
        assertBounded("counted list item", 96, { int = lists.shortSized[2].valueB.toInt() }, { int = largeLists.shortSized[2].valueB.toInt() })
        assertBounded("terminated list item", 192, { int = lists.nullTerminated[2].valueB.toInt() }, { int = largeLists.nullTerminated[2].valueB.toInt() })

        val value: EncodeMapFixtures.Value = EncodeMapFixturesValueData(2)
        val entries = mapOf<EncodeMapFixtures.Key, EncodeMapFixtures.Value>(EncodeMapFixturesKeyData(1u) to value, EncodeMapFixturesKeyData(2u) to value)
        val maps = EncodeMapFixturesMapContainerView(entries, entries, entries, entries, entries, entries, entries)
        val largeMaps = EncodeMapFixturesMapContainerView.wrapRange(padded(maps.bytes), 0, maps.bytes.size)
        assertBounded("map", 512, { any = maps.lengthPrefix }, { any = largeMaps.lengthPrefix })
    }
}
