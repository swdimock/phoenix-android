package com.phoenix.launcher.phone

import com.google.common.truth.Truth.assertThat
import com.phoenix.fytipc.bt.BtContact
import org.junit.Test

class PhoneNumbersTest {
    @Test
    fun `numbers match across country code and punctuation but not partial or service codes`() {
        val book = PhoneBook(
            listOf(BtContact("Alex", "+12025550101"), BtContact("Casey", "2025550102"), BtContact("Sam", "+442079460001")),
        )
        assertThat(book.name("(202) 555-0101")).isEqualTo("Alex")
        assertThat(book.name("1 202 555 0101")).isEqualTo("Alex")
        assertThat(book.name("+1 (202) 555-0102")).isEqualTo("Casey")
        assertThat(book.name("+44 20 7946 0001")).isEqualTo("Sam")
        assertThat(book.name("5550101")).isNull()
        assertThat(book.name("+442025550101")).isNull()
        assertThat(book.name("*2025550101#")).isNull()
        assertThat(book.name("")).isNull()
    }

    @Test
    fun `shared lines and nameless entries never invent a caller name`() {
        val book = PhoneBook(
            listOf(BtContact("Alex", "2025550101"), BtContact("Sam", "+12025550101"), BtContact("1234", "1234")),
        )
        assertThat(book.name("2025550101")).isNull()
        assertThat(book.name("1234")).isNull()
    }

    @Test
    fun `display retains the country code and does not transform short or special numbers`() {
        assertThat(formatNumber("+12025550101")).isEqualTo("+1 (202) 555-0101")
        assertThat(formatNumber("2025550101")).isEqualTo("(202) 555-0101")
        assertThat(formatNumber("12025550101")).isEqualTo("1 (202) 555-0101")
        assertThat(formatNumber("+442079460001")).isEqualTo("+442079460001")
        assertThat(formatNumber("*21*01234#")).isEqualTo("*21*01234#")
        assertThat(formatNumber("911")).isEqualTo("911")
        assertThat(formatDuration(0)).isEqualTo("00:00")
        assertThat(formatDuration(125)).isEqualTo("02:05")
        assertThat(formatDuration(6030)).isEqualTo("100:30")
    }
}
