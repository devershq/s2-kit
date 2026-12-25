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

import java.util.List;
import java.util.function.Function;

/**
 * One slice of a keyset-paginated list ({@link S2Keyset}): the rows and the cursor for the next slice.
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 키셋 페이지 처리({@link S2Keyset}) 목록의 한 묶음 — 행과 다음 묶음의 커서.
 *
 * @param <T>        Row type | 행 형
 * @param items      Rows of this slice | 이 묶음의 행
 * @param nextCursor Cursor for the next slice; {@code null} when this is the last one | 다음 묶음 커서. 마지막이면 {@code null}
 * @author devers2
 * @since 1.4.0
 */
public record S2KeysetPage<T>(List<T> items, String nextCursor) {

    public S2KeysetPage {
        items = List.copyOf(items);
    }

    /**
     * Builds a slice from rows fetched with {@code limit size + 1}: the extra row only tells that a next slice exists.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * {@code limit size + 1} 로 받은 행으로 묶음을 만든다. 하나 더 받은 행은 다음 묶음이 있는지만 알려 주고 버린다.
     *
     * @param <T>      Row type | 행 형
     * @param fetched  Rows fetched with {@code size + 1} as the limit | {@code size + 1} 개로 받은 행
     * @param size     Slice size | 묶음 크기
     * @param cursorOf Builds the cursor of a row, usually {@code r -> keyset.cursor(r.a(), r.id())} | 행의 커서를 만드는 함수
     * @return Slice | 묶음
     */
    public static <T> S2KeysetPage<T> of(List<T> fetched, int size, Function<? super T, String> cursorOf) {
        if (size < 1) {
            throw new IllegalArgumentException("Keyset page size must be at least 1");
        }
        if (fetched.size() <= size) {
            return new S2KeysetPage<>(fetched, null);
        }
        List<T> items = fetched.subList(0, size);
        return new S2KeysetPage<>(items, cursorOf.apply(items.get(size - 1)));
    }

    /**
     * Whether a next slice exists.
     * <p>
     * <b>[한국어 설명]</b>
     * </p>
     * 다음 묶음이 있는지.
     *
     * @return {@code true} if {@link #nextCursor()} is set | {@link #nextCursor()} 가 있으면 {@code true}
     */
    public boolean hasNext() {
        return nextCursor != null;
    }
}
