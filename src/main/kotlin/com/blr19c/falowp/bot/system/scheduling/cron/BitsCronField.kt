package com.blr19c.falowp.bot.system.scheduling.cron

import java.time.DateTimeException
import java.time.temporal.Temporal
import java.time.temporal.ValueRange

/**
 * 使用bit集合表示可取值的Cron字段
 */
internal class BitsCronField private constructor(
    type: Type,
    private val bits: Long,
) : CronField(type) {

    /**
     * 获取当前字段匹配的当前或下一个时间
     */
    override fun nextOrSame(temporal: Temporal): Temporal? {
        var candidate = temporal
        repeat(CronExpression.MAX_ATTEMPTS) {
            val current = type()[candidate]
            val next = nextSetBit(current)
            if (next == current) {
                return if (candidate === temporal) candidate else type().reset(candidate)
            }
            // 进位已将当前字段归到最小值，重新匹配以免在零点、月初等边界重复进位
            candidate = if (next == -1) type().rollForward(candidate) else type().elapseUntil(candidate, next)
        }
        return null
    }

    /**
     * 查找下一个已设置的位置，纳秒值可能超出位图范围
     */
    private fun nextSetBit(fromIndex: Int): Int {
        if (fromIndex >= Long.SIZE_BITS) return -1
        val result = bits and (MASK shl fromIndex)
        return if (result != 0L) java.lang.Long.numberOfTrailingZeros(result) else -1
    }

    override fun hashCode(): Int = java.lang.Long.hashCode(bits)

    override fun equals(other: Any?): Boolean {
        return this === other || other is BitsCronField && type() == other.type() && bits == other.bits
    }

    override fun toString(): String {
        val builder = StringBuilder(type().toString()).append(" {")
        var i = nextSetBit(0)
        var first = true
        while (i != -1) {
            if (!first) {
                builder.append(", ")
            }
            builder.append(i)
            first = false
            i = nextSetBit(i + 1)
        }
        return builder.append('}').toString()
    }

    companion object {
        private const val MASK = -0x1L
        private const val BIT_0 = 1L

        private val ZERO_NANOS: BitsCronField by lazy(LazyThreadSafetyMode.PUBLICATION) {
            BitsCronField(Type.NANO, BIT_0)
        }

        /**
         * 创建纳秒归零字段
         */
        fun zeroNanos(): BitsCronField = ZERO_NANOS

        /**
         * 解析秒字段
         */
        fun parseSeconds(value: String): BitsCronField = parseField(value, Type.SECOND)

        /**
         * 解析分钟字段
         */
        fun parseMinutes(value: String): BitsCronField = parseField(value, Type.MINUTE)

        /**
         * 解析小时字段
         */
        fun parseHours(value: String): BitsCronField = parseField(value, Type.HOUR)

        /**
         * 解析日期字段
         */
        fun parseDaysOfMonth(value: String): BitsCronField = parseDate(value, Type.DAY_OF_MONTH)

        /**
         * 解析月份字段
         */
        fun parseMonth(value: String): BitsCronField = parseField(value, Type.MONTH)

        /**
         * 解析星期字段
         */
        fun parseDaysOfWeek(value: String): BitsCronField {
            val result = parseDate(value, Type.DAY_OF_WEEK)
            // Cron 允许用 0 表示星期日，java.time 统一使用 7
            if (result.bits and BIT_0 == 0L) return result
            return BitsCronField(Type.DAY_OF_WEEK, (result.bits and BIT_0.inv()) or (BIT_0 shl 7))
        }

        private fun parseDate(value: String, type: Type): BitsCronField {
            val normalized = if (value == "?") "*" else value
            return parseField(normalized, type)
        }

        private fun parseField(value: String, type: Type): BitsCronField {
            return try {
                var bits = 0L
                var start = 0
                while (start <= value.length) {
                    val comma = value.indexOf(',', start).let { if (it == -1) value.length else it }
                    require(comma > start) { "Empty cron field segment" }
                    val segment = value.substring(start, comma)
                    val slashPos = segment.indexOf('/')
                    if (slashPos == -1) {
                        bits = bits or mask(parseRange(segment, type))
                    } else {
                        val rangeStr = segment.substring(0, slashPos)
                        val delta = segment.substring(slashPos + 1).toInt()
                        require(delta > 0) { "Incrementer delta must be 1 or higher" }

                        var range = parseRange(rangeStr, type)
                        if ('-' !in rangeStr) {
                            range = ValueRange.of(range.minimum, type.range().maximum)
                        }
                        bits = bits or mask(range, delta)
                    }
                    if (comma == value.length) {
                        break
                    }
                    start = comma + 1
                }
                BitsCronField(type, bits)
            } catch (ex: DateTimeException) {
                throw IllegalArgumentException("${ex.message} '$value'", ex)
            } catch (ex: IllegalArgumentException) {
                throw IllegalArgumentException("${ex.message} '$value'", ex)
            }
        }

        private fun parseRange(value: String, type: Type): ValueRange {
            if (value == "*") {
                return type.range()
            }
            val hyphenPos = value.indexOf('-')
            if (hyphenPos == -1) {
                val point = type.checkValidValue(value.toInt())
                return ValueRange.of(point.toLong(), point.toLong())
            }

            var min = value.substring(0, hyphenPos).toInt()
            var max = value.substring(hyphenPos + 1).toInt()
            min = type.checkValidValue(min)
            max = type.checkValidValue(max)
            if (type == Type.DAY_OF_WEEK && min == 7) {
                // If used as range minimum, Sunday means 0.
                min = 0
            }
            return ValueRange.of(min.toLong(), max.toLong())
        }

        private fun mask(range: ValueRange): Long {
            if (range.minimum == range.maximum) {
                return BIT_0 shl range.minimum.toInt()
            }
            val minMask = MASK shl range.minimum.toInt()
            val maxMask = MASK ushr -(range.maximum + 1).toInt()
            return minMask and maxMask
        }

        private fun mask(range: ValueRange, delta: Int): Long {
            if (delta == 1) {
                return mask(range)
            }
            var bits = 0L
            var i = range.minimum.toInt()
            while (i <= range.maximum) {
                bits = bits or (BIT_0 shl i)
                i += delta
            }
            return bits
        }
    }
}
