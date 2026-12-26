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
package io.github.devers2.s2kit.support;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.filter.FilterFactory;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.PageDrawer;
import org.apache.pdfbox.rendering.PageDrawerParameters;

import io.github.devers2.s2kit.S2KitMessages;
import io.github.devers2.s2util.core.S2Util;
import io.github.devers2.s2util.log.S2LogManager;
import io.github.devers2.s2util.log.S2Logger;

/**
 * Draws a PDF page, leaving out pictures that need far more memory or time than an ordinary picture
 * <p>
 * <b>[한국어 설명]</b>
 * </p>
 * 쪽을 그리되, 메모리를 바닥내거나 CPU 를 오래 붙들 그림은 풀기 전에 빼고 나머지를 그린다. 깨진 그림을 PDFBox 가 빼고 그리는 것과 같다.
 */
final class S2PdfDrawer extends PageDrawer {

    private static final S2Logger logger = S2LogManager.getLogger(S2PdfDrawer.class);

    /** 확인한 그림 → 문제가 없으면 빈 문자열, 있으면 까닭. 같은 그림을 여러 번 그리는 쪽이 많다 */
    private final Map<COSBase, String> checked = new IdentityHashMap<>();
    private final Budget budget = new Budget();

    private S2PdfDrawer(PageDrawerParameters parameters) throws IOException {
        super(parameters);
    }

    static PDFRenderer renderer(PDDocument document) {
        return new PDFRenderer(document) {
            @Override
            protected PageDrawer createPageDrawer(PageDrawerParameters parameters) throws IOException {
                return new S2PdfDrawer(parameters);
            }
        };
    }

    /** 한 쪽에서 풀 그림의 화소를 모두 더한 수를 제한한다 */
    static final class Budget {
        private static final long MAX = S2ImageUtil.MAX_PIXELS * 20;
        private long pixels;

        void add(long more) throws IOException {
            if (pixels + more > MAX) {
                throw new IOException("The pictures of the page have more than " + MAX + " pixels in total");
            }
            pixels += more;
        }
    }

    @Override
    public void drawImage(PDImage image) throws IOException {
        // 본문에 바로 적은 그림은 processOperator 에서 확인한 것과 다른 것(크기)을 보므로, 그 결과와 섞이지 않게 여기서만 기억한다
        var problem = checked.get(image.getCOSObject());
        if (problem == null) {
            problem = problem(() -> check(image));
            checked.put(image.getCOSObject(), problem);
        }
        if (problem.isEmpty()) {
            super.drawImage(image);
        }
    }

    /** 본문에 바로 적은 그림(BI)은 PDFBox 가 {@link #drawImage}를 부르기 전에 이미 풀므로 먼저 확인한다 */
    @Override
    protected void processOperator(Operator operator, List<COSBase> operands) throws IOException {
        var parameters = operator.getImageParameters();
        if (parameters == null || operator.getImageData() == null || problem(() -> checkInline(parameters, operator.getImageData())).isEmpty()) {
            super.processOperator(operator, operands);
        }
    }

    @FunctionalInterface
    private interface Check {
        void run() throws IOException;
    }

    /** 문제가 없으면 빈 문자열, 있으면 로그에 남기고 그 까닭 */
    private static String problem(Check check) {
        try {
            check.run();
            return "";
        } catch (IOException | RuntimeException e) {
            if (S2Util.isKorean()) {
                logger.warn("PDF 쪽을 그릴 때 이 그림은 뺍니다: {}", e.getMessage());
            } else {
                logger.warn("Leaving a picture out of the drawn PDF page: {}", e.getMessage());
            }
            return e.toString();
        }
    }

    private void check(PDImage image) throws IOException {
        long width = image.getWidth();
        long height = image.getHeight();
        var masked = false;
        if (image instanceof PDImageXObject xobject) {
            if (xobject.getStream().getFilters().contains(COSName.JPX_DECODE)) {
                return; // 크기도 색도 풀어야 안다. 따로 넣은 라이브러리가 있을 때만 풀린다
            }
            S2PdfImages.readJpeg(xobject);
            var soft = xobject.getSoftMask();
            var mask = soft != null ? soft : xobject.getMask();
            if (mask != null) {
                S2PdfImages.readJpeg(mask);
                masked = true;
                width = Math.max(width, mask.getWidth()); // 둘 가운데 큰 쪽에 맞춰 늘린다
                height = Math.max(height, mask.getHeight());
            }
        }
        // 색 성분 + 화면용 RGB + 마스크. 1비트 흑백만 화소당 1바이트로 푼다
        int components = image.isStencil() ? 1 : image.getColorSpace().getNumberOfComponents();
        var plain = image.getBitsPerComponent() == 1 && components == 1 && !masked && !image.isStencil();
        S2PdfImages.requireSize(width, height, plain ? 1 : components + 4 + (masked ? 4 : 0));
        budget.add(width * height);
    }

    private void checkInline(COSDictionary parameters, byte[] data) throws IOException {
        var filters = new ArrayList<COSName>();
        var written = parameters.getDictionaryObject(COSName.F, COSName.FILTER);
        if (written instanceof COSName name) {
            filters.add(name);
        } else if (written instanceof COSArray names) {
            for (int i = 0; i < names.size(); i++) {
                filters.add((COSName) names.getObject(i));
            }
        }
        int at = S2PdfImages.jpegFilter(filters);
        if (at < 0) {
            return; // 크기는 그리기 직전에 확인한다
        }
        for (int i = 0; i < at; i++) {
            var out = new ByteArrayOutputStream();
            FilterFactory.INSTANCE.getFilter(filters.get(i)).decode(new ByteArrayInputStream(data), out, parameters, i);
            data = out.toByteArray();
        }
        S2PdfImages.checkJpeg(data);
    }
}
