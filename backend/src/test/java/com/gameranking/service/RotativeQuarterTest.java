package com.gameranking.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class RotativeQuarterTest {

    @Test
    void trimestresComecamEmJaneiroAbrilJulhoEOutubro() {
        assertThat(RotativeListService.periodoDe(LocalDate.of(2027, 1, 1))).isEqualTo("2027-T1");
        assertThat(RotativeListService.periodoDe(LocalDate.of(2027, 3, 31))).isEqualTo("2027-T1");
        assertThat(RotativeListService.periodoDe(LocalDate.of(2027, 4, 1))).isEqualTo("2027-T2");
        assertThat(RotativeListService.periodoDe(LocalDate.of(2027, 6, 30))).isEqualTo("2027-T2");
        assertThat(RotativeListService.periodoDe(LocalDate.of(2027, 7, 1))).isEqualTo("2027-T3");
        assertThat(RotativeListService.periodoDe(LocalDate.of(2027, 10, 1))).isEqualTo("2027-T4");
        assertThat(RotativeListService.periodoDe(LocalDate.of(2027, 12, 31))).isEqualTo("2027-T4");
    }
}
