/**
 * S2 Kit Library
 *
 * Copyright 2020 - 2026 devers2 (이승수, Daejeon, Korea)
 * Contact: eseungsu.dev@gmail.com
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * For more information, please see the LICENSE file in the root directory.
 */
package io.github.devers2.s2kit.pagination;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;

/**
 * Keyset (seek) pagination: load "the rows after the last one I got" instead of "page N". Rows added or removed while the user scrolls
 * do not shift later pages, so nothing is shown twice or skipped, and deep pages stay as fast as the first (an index on the sort keys is
 * used instead of {@code OFFSET}). Fits infinite scroll and "next / previous item" navigation; page numbers are not available.
 * <p>
 * Declare the sort keys once. The <b>last key must be unique</b> (usually the primary key) so ties are ordered. Keys must not be
 * {@code null} — wrap nullable columns in {@code coalesce(...)}. The cursor is an opaque URL-safe string holding the last row's key values.
 * It is not signed: a client can change it, which only changes where the list starts, so never put anything secret in a key.
 * <p>
 * If a sort key changes while users scroll (a score, a view count), a row can move across the cursor: it may be skipped, or — if it can
 * move down — appear twice. Remove repeated ids on the client for such lists.
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 키셋(seek) 페이지 처리 — "N 쪽" 대신 "마지막으로 받은 행 다음부터" 불러온다. 보는 사이 행이 더해지거나 빠져도 뒤쪽 쪽이 밀리지 않아 같은 행이
 * 두 번 나오거나 건너뛰지 않고, 뒤로 갈수록 느려지지도 않는다({@code OFFSET} 대신 정렬 키 인덱스를 씀). 무한 스크롤과 "다음·이전 항목" 이동에
 * 맞고, 쪽 번호는 만들 수 없다.
 * <p>
 * 정렬 키를 한 번 정의한다. <b>마지막 키는 유일해야</b> 한다(보통 기본 키 — 같은 값끼리 순서를 정함). 키 값은 {@code null} 이면 안 된다(null 이 될 수 있는
 * 열은 {@code coalesce(...)} 로 감쌈). 커서는 마지막 행의 키 값을 담은 URL 에 그대로 쓸 수 있는 문자열이다. 서명하지 않으므로 사용자가 바꿀 수 있으나
 * 목록이 시작하는 자리만 바뀔 뿐이다 — 비밀인 값을 키로 쓰지 않는다.
 * <p>
 * 점수·조회 수처럼 보는 사이 바뀌는 값으로 정렬하면 행이 커서를 넘어 움직일 수 있다 — 건너뛰거나, 값이 내려갈 수 있으면 두 번 나올 수 있다.
 * 그런 목록은 화면에서 이미 받은 id 를 다시 넣지 않는다.
 *
 * <pre>{@code
 * S2Keyset keyset = S2Keyset.of(
 *         S2Keyset.desc("p.starts_at", Timestamp.class),
 *         S2Keyset.desc("p.id", Long.class));
 *
 * S2Keyset.Condition after = keyset.after(cursor);          // cursor 가 비면 첫 쪽(조건 없음)
 * List<Object> params = new ArrayList<>(List.of(categoryId));
 * params.addAll(after.params());
 * params.add(size + 1);                                     // 하나 더 받아 다음 쪽이 있는지 안다
 * List<Card> rows = jdbc.query("select ... where p.category_id = ?" + after.and()
 *         + " order by " + keyset.orderBy() + " limit ?", mapper, params.toArray());
 *
 * S2KeysetPage<Card> page = S2KeysetPage.of(rows, size, c -> keyset.cursor(c.startsAt(), c.id()));
 * // page.items() 를 그리고, page.nextCursor() 가 null 이 아니면 "더 불러오기" 주소에 넣는다
 * }</pre>
 *
 * @author devers2
 * @since 1.4.0
 */
public final class S2Keyset {

    /** Sort direction | 정렬 방향 */
    public enum Direction {
        ASC, DESC
    }

    /**
     * One sort key.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 정렬 키 하나.
     *
     * @param expression SQL/JPQL expression, e.g. {@code p.starts_at} (written into the query as is — never from user input) | 쿼리에
     *                   그대로 들어가는 식, 예: {@code p.starts_at} (사용자 입력을 넣지 않음)
     * @param direction  Sort direction | 정렬 방향
     * @param type       Type of the bound value; one of {@code Long, Integer, Short, String, Boolean, BigDecimal, Instant,
     *                   Timestamp, LocalDateTime, LocalDate, OffsetDateTime} | 바인딩할 값의 형
     */
    public record Key(String expression, Direction direction, Class<?> type) {

        public Key {
            if (expression == null || expression.isBlank()) {
                throw new IllegalArgumentException("Keyset key expression is required");
            }
            Objects.requireNonNull(direction, "direction");
            Objects.requireNonNull(type, "type");
            if (!SUPPORTED.contains(type)) {
                throw new IllegalArgumentException("Unsupported keyset key type: " + type.getName() + " (supported: " + SUPPORTED + ")");
            }
        }

        private String operator(boolean forward) {
            return (direction == Direction.ASC) == forward ? ">" : "<";
        }

        private String order(boolean forward) {
            return expression + ((direction == Direction.ASC) == forward ? " asc" : " desc");
        }
    }

    /**
     * A where-clause fragment and its bind values, in order.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * where 절 조각과 바인딩 값(순서대로).
     *
     * @param sql    Condition without a leading {@code and}; empty when there is no cursor | 앞에 {@code and} 가 없는 조건. 커서가 없으면 빈 문자열
     * @param params Values for the {@code ?} placeholders in {@code sql} | {@code sql} 의 {@code ?} 에 넣을 값
     */
    public record Condition(String sql, List<Object> params) {

        /** No condition (first page) | 조건 없음(첫 쪽) */
        public static final Condition NONE = new Condition("", List.of());

        public Condition {
            params = List.copyOf(params);
        }

        /**
         * {@code " and (" + sql + ")"}, or an empty string when there is no condition — append it after an existing where clause.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 기존 where 절 뒤에 붙일 {@code " and (조건)"}. 조건이 없으면 빈 문자열.
         *
         * @return Fragment to append | 붙일 조각
         */
        public String and() {
            return sql.isEmpty() ? "" : " and (" + sql + ")";
        }

        /**
         * Whether there is no condition.
         * <p>
         * <b>[한국어 설명]</b>
         * </p>
         * 조건이 없는지.
         *
         * @return {@code true} for the first page | 첫 쪽이면 {@code true}
         */
        public boolean isEmpty() {
            return sql.isEmpty();
        }
    }

    private static final List<Class<?>> SUPPORTED = List.of(Long.class, Integer.class, Short.class, String.class, Boolean.class,
            BigDecimal.class, Instant.class, Timestamp.class, LocalDateTime.class, LocalDate.class, OffsetDateTime.class);
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();

    private final List<Key> keys;

    private S2Keyset(List<Key> keys) {
        this.keys = List.copyOf(keys);
    }

    /**
     * Defines the sort keys, most significant first. The last key must be unique.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 정렬 키를 앞선 것부터 정의한다. 마지막 키는 유일해야 한다.
     *
     * @param keys Sort keys | 정렬 키
     * @return Keyset | 키셋
     */
    public static S2Keyset of(Key... keys) {
        if (keys == null || keys.length == 0) {
            throw new IllegalArgumentException("At least one keyset key is required");
        }
        return new S2Keyset(List.of(keys));
    }

    /**
     * Ascending key.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 오름차순 키.
     *
     * @param expression Expression | 식
     * @param type       Value type | 값의 형
     * @return Key | 키
     */
    public static Key asc(String expression, Class<?> type) {
        return new Key(expression, Direction.ASC, type);
    }

    /**
     * Descending key.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 내림차순 키.
     *
     * @param expression Expression | 식
     * @param type       Value type | 값의 형
     * @return Key | 키
     */
    public static Key desc(String expression, Class<?> type) {
        return new Key(expression, Direction.DESC, type);
    }

    /**
     * Sort keys.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 정렬 키.
     *
     * @return Keys | 키 목록
     */
    public List<Key> keys() {
        return keys;
    }

    /**
     * Order-by list (without {@code order by}) in the declared direction, e.g. {@code p.starts_at desc, p.id desc}.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 정의한 방향의 정렬 목록({@code order by} 는 빼고).
     *
     * @return Order-by list | 정렬 목록
     */
    public String orderBy() {
        return orderBy(true);
    }

    /**
     * Order-by list in the opposite direction — use with {@link #before(String)} and reverse the fetched rows.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 반대 방향 정렬 목록 — {@link #before(String)} 과 함께 쓰고, 받은 행은 뒤집어서 쓴다.
     *
     * @return Reversed order-by list | 반대 방향 정렬 목록
     */
    public String reverseOrderBy() {
        return orderBy(false);
    }

    /**
     * Condition for the rows that come after the cursor in {@link #orderBy()} order. A blank cursor gives {@link Condition#NONE}.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * {@link #orderBy()} 순서에서 커서 뒤에 오는 행의 조건. 커서가 비면 {@link Condition#NONE}.
     *
     * @param cursor Cursor from {@link #cursor(Object...)} or {@link S2KeysetPage#nextCursor()} | 커서
     * @return Condition | 조건
     * @throws IllegalArgumentException If the cursor is malformed | 커서 형식이 틀리면
     */
    public Condition after(String cursor) {
        return condition(cursor, true);
    }

    /**
     * Condition for the rows that come before the cursor — fetch with {@link #reverseOrderBy()} (nearest first).
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 커서 앞에 오는 행의 조건 — {@link #reverseOrderBy()} 로 받으면 가까운 것부터 나온다.
     *
     * @param cursor Cursor | 커서
     * @return Condition | 조건
     * @throws IllegalArgumentException If the cursor is malformed | 커서 형식이 틀리면
     */
    public Condition before(String cursor) {
        return condition(cursor, false);
    }

    /**
     * Builds a cursor from one row's key values, in key order.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 한 행의 키 값(키 순서대로)으로 커서를 만든다.
     *
     * @param values Key values ({@code Timestamp} and {@code Instant} are interchangeable) | 키 값
     * @return Cursor | 커서
     * @throws IllegalArgumentException If the count is wrong or a value is {@code null} | 개수가 틀리거나 값이 {@code null} 이면
     */
    public String cursor(Object... values) {
        if (values == null || values.length != keys.size()) {
            throw new IllegalArgumentException("Keyset cursor needs " + keys.size() + " values");
        }
        var joiner = new StringJoiner(".");
        for (int i = 0; i < values.length; i++) {
            if (values[i] == null) {
                throw new IllegalArgumentException("Keyset key value must not be null: " + keys.get(i).expression());
            }
            joiner.add(B64.encodeToString(text(values[i]).getBytes(StandardCharsets.UTF_8)));
        }
        return joiner.toString();
    }

    /**
     * Reads a cursor back into typed key values.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 커서를 키 형에 맞는 값으로 되돌린다.
     *
     * @param cursor Cursor | 커서
     * @return Values in key order | 키 순서의 값
     * @throws IllegalArgumentException If the cursor is malformed | 커서 형식이 틀리면
     */
    public List<Object> values(String cursor) {
        String[] parts = cursor == null ? new String[0] : cursor.split("\\.", -1);
        if (parts.length != keys.size()) {
            throw new IllegalArgumentException("Invalid keyset cursor: expected " + keys.size() + " parts");
        }
        var values = new ArrayList<>(parts.length);
        for (int i = 0; i < parts.length; i++) {
            try {
                values.add(parse(new String(B64D.decode(parts[i]), StandardCharsets.UTF_8), keys.get(i).type()));
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("Invalid keyset cursor value for " + keys.get(i).expression(), e);
            }
        }
        return Collections.unmodifiableList(values);
    }

    private String orderBy(boolean forward) {
        var joiner = new StringJoiner(", ");
        keys.forEach(k -> joiner.add(k.order(forward)));
        return joiner.toString();
    }

    // (k1 op ?) or (k1 = ? and k2 op ?) or … 앞에 "k1 op= ?" 를 두어 첫 키 인덱스로 범위를 먼저 좁히게 한다
    private Condition condition(String cursor, boolean forward) {
        if (cursor == null || cursor.isBlank()) {
            return Condition.NONE;
        }
        List<Object> values = values(cursor.trim());
        var params = new ArrayList<>();
        var sql = new StringBuilder();
        Key first = keys.get(0);
        if (keys.size() > 1) {
            sql.append(first.expression()).append(' ').append(first.operator(forward)).append("= ? and (");
            params.add(values.get(0));
        }
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                sql.append(" or ");
            }
            sql.append('(');
            for (int j = 0; j < i; j++) {
                sql.append(keys.get(j).expression()).append(" = ? and ");
                params.add(values.get(j));
            }
            sql.append(keys.get(i).expression()).append(' ').append(keys.get(i).operator(forward)).append(" ?)");
            params.add(values.get(i));
        }
        if (keys.size() > 1) {
            sql.append(')');
        }
        return new Condition(sql.toString(), params);
    }

    private static String text(Object value) {
        if (value instanceof Timestamp ts) {
            return ts.toInstant().toString();
        }
        if (value instanceof BigDecimal bd) {
            return bd.toPlainString();
        }
        return value.toString();
    }

    private static Object parse(String text, Class<?> type) {
        if (type == Long.class) {
            return Long.valueOf(text);
        }
        if (type == Integer.class) {
            return Integer.valueOf(text);
        }
        if (type == Short.class) {
            return Short.valueOf(text);
        }
        if (type == String.class) {
            return text;
        }
        if (type == Boolean.class) {
            if (!"true".equals(text) && !"false".equals(text)) {
                throw new IllegalArgumentException("Not a boolean: " + text);
            }
            return Boolean.valueOf(text);
        }
        if (type == BigDecimal.class) {
            return new BigDecimal(text);
        }
        if (type == Instant.class) {
            return Instant.parse(text);
        }
        if (type == Timestamp.class) {
            return Timestamp.from(Instant.parse(text));
        }
        if (type == LocalDateTime.class) {
            return LocalDateTime.parse(text);
        }
        if (type == LocalDate.class) {
            return LocalDate.parse(text);
        }
        return OffsetDateTime.parse(text);
    }
}
