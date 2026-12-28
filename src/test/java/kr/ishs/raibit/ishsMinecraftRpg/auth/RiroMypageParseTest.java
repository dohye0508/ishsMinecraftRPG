package kr.ishs.raibit.ishsMinecraftRpg.auth;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 리로스쿨 마이페이지에서 이름/학번을 꺼내는 부분을 가짜 HTML 로 확인한다. (실제 서버에 접속하지 않는다) */
class RiroMypageParseTest {

    private static Document page(String rows) {
        return Jsoup.parse("<table>" + rows + "</table>");
    }

    @Test
    void valueInTheNextCell() {
        Document doc = page("""
                <tr><td class="td_title">아이디</td><td class="input_disabled">25-00000</td>
                    <td class="td_title">이름</td><td class="input_disabled">홍길동</td></tr>
                <tr><td class="td_title">비밀번호</td><td><button>변경</button></td>
                    <td class="td_title">학번</td><td class="input_disabled">20415</td></tr>
                """);
        assertEquals("홍길동", RiroSchoolAuth.extractByTitle(doc, "이름", "성명"));
        assertEquals("20415", RiroSchoolAuth.extractByTitle(doc, "학번", "학번/사번"));
    }

    @Test
    void valueInsideADisabledInput() {
        Document doc = page("""
                <tr><td class="td_title">학번</td>
                    <td><input type="text" class="input_disabled" value="20415" disabled></td></tr>
                """);
        assertEquals("20415", RiroSchoolAuth.extractByTitle(doc, "학번"));
    }

    @Test
    void skipsEmptyCellsAndEmptyTitleCellsBeforeTheValue() {
        Document doc = page("""
                <tr><td class="td_title">학번</td><td class="td_title"></td><td></td>
                    <td><span class="input_disabled">20415</span></td>
                    <td class="td_title">성별</td><td class="input_disabled">남</td></tr>
                """);
        assertEquals("20415", RiroSchoolAuth.extractByTitle(doc, "학번"));
    }

    @Test
    void doesNotTakeTheNextFieldsValue() {
        Document doc = page("""
                <tr><td class="td_title">학번</td><td></td>
                    <td class="td_title">성별</td><td class="input_disabled">남</td></tr>
                """);
        assertEquals("", RiroSchoolAuth.extractByTitle(doc, "학번"));
    }

    @Test
    void titleWithExtraSpacesOrRequiredMark() {
        Document doc = page("""
                <tr><td class="td_title">학&nbsp;번 *</td><td class="input_disabled">20415</td></tr>
                """);
        assertEquals("20415", RiroSchoolAuth.extractByTitle(doc, "학번"));
    }

    @Test
    void neverReadsPasswordOrHiddenInputs() {
        Document doc = page("""
                <tr><td class="td_title">학번</td>
                    <td><input type="hidden" value="secret-token"><input type="password" value="pw"></td></tr>
                """);
        assertEquals("", RiroSchoolAuth.extractByTitle(doc, "학번"));
    }

    @Test
    void diagnosticsDescribeStructureWithoutValues() {
        Document doc = page("""
                <tr><td class="td_title">이름</td><td class="input_disabled">홍길동</td>
                    <td class="td_title">학번</td><td><input type="text" class="x" value="20415"></td></tr>
                """);
        String text = RiroSchoolAuth.describeTitles(doc);
        assertTrue(text.contains("[이름][학번]"), text);
        assertTrue(text.contains("input.x[type=text]+값"), text);
        assertFalse(text.contains("20415"), text);
        assertFalse(text.contains("홍길동"), text);
    }

    @Test
    void teacherAndGraduateKeywordClassificationWorks() {
        assertTrue(RiroSchoolAuth.isTeacherRole("교사"));
        assertTrue(RiroSchoolAuth.isTeacherRole("교원"));
        assertFalse(RiroSchoolAuth.isTeacherRole("학생"));
        assertFalse(RiroSchoolAuth.isTeacherRole("졸업"));
        assertFalse(RiroSchoolAuth.isTeacherRole("졸업생 교사"));
        assertFalse(RiroSchoolAuth.isTeacherRole(""));
    }

    @Test
    void boundedBodyReaderAllowsWithinLimitAndRejectsOversizedStream() throws Exception {
        byte[] ok = "hello world".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertEquals("hello world", RiroSchoolAuth.readBounded(new java.io.ByteArrayInputStream(ok), ok.length));
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                () -> RiroSchoolAuth.readBounded(new java.io.ByteArrayInputStream(ok), ok.length - 1));
    }
}
