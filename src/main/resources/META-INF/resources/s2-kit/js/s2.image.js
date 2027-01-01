/**
 * S2 Kit Library
 *
 * Copyright 2020 - 2027 devers2 (이승수, Daejeon, Korea)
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

/**
 * Picks image files and shrinks photos in the browser before upload.
 * <p><b>[한국어 설명]</b></p>
 * 사진 파일 고르기와 올리기 전 브라우저에서 사진 줄이기.
 * <ul>
 *   <li>{@link S2Image.isImage} — 휴대폰이 파일 형식(type)을 비워 넘겨도 확장자로 사진을 알아본다(안드로이드 "내 파일" 등).</li>
 *   <li>{@link S2Image.shrink} — 긴 변을 줄이고 JPEG 로 다시 저장한다. 휴대폰 사진 수 MB 가 수백 KB 가 되어 모바일 데이터·업로드 시간·
 *       프록시 크기 제한 문제를 줄이고, 브라우저가 읽을 수 있으면 HEIC 같은 형식도 JPEG 로 바뀐다.
 *       읽지 못하면 원본을 그대로 돌려준다(서버가 판단). 서버는 받은 사진을 반드시 다시 검사·저장한다.</li>
 * </ul>
 *
 * @example
 * import { S2Image } from '/s2-kit/js/s2.image.js';
 * const files = S2Image.imageFiles(input);                    // 사진만
 * const small = await S2Image.shrink(files[0], { maxSide: 2048 });
 * formData.append('file', small);
 *
 * @author devers2
 * @since  2026
 * @version 1.0
 */

/** Extensions treated as images when the browser gives no type | 형식이 비었을 때 사진으로 보는 확장자 */
const IMAGE_EXTENSIONS = /\.(jpe?g|png|gif|webp|heic|heif|avif|bmp)$/i;

/** Default shrink options | 줄이기 기본값 */
const DEFAULTS = {
  maxSide: 2048, // 긴 변(px)
  quality: 0.85, // JPEG 품질
  keepUnder: 1024 * 1024, // 이미 작은 JPEG·PNG 는 이 크기(바이트) 이하면 그대로 둔다
  maxBytes: 0 // 결과가 이보다 크면 품질을 낮춰 다시 저장(0 이면 하지 않음) — 서버의 무손실 상한과 맞추면 서버가 다시 압축하지 않는다
};

/** maxBytes 를 넘을 때 차례로 시도하는 품질 — 이보다 낮추면 휴대폰 화면에서도 뭉개짐이 보인다 */
const FALLBACK_QUALITIES = [0.75, 0.65];

/** 다시 그리지 않고 그대로 보내도 되는 형식 — 움직이는 GIF 는 그림 한 장으로 바뀌므로 그대로 */
const KEEP_AS_IS = /^image\/gif$/i;
/** 서버·브라우저 어디서나 읽히는 형식 — 크기가 맞으면 원본을 그대로 보낸다 */
const WEB_SAFE = /^image\/(jpeg|png)$/i;

export const S2Image = {
  /**
   * Whether the file is an image — by type, or by extension when the type is missing.
   * <p><b>[한국어 설명]</b></p>
   * 사진 파일인지 — 형식(type)으로 보고, 형식이 비었거나 {@code application/octet-stream} 이면 확장자로 본다.
   *
   * @param {{name?: string, type?: string}|null} file
   * @returns {boolean}
   */
  isImage(file) {
    if (!file) return false;
    const type = file.type || '';
    if (/^image\//i.test(type)) return true;
    return (type === '' || type === 'application/octet-stream') && IMAGE_EXTENSIONS.test(file.name || '');
  },

  /**
   * Image files from a file input, paste or drop ({@code files} of an input or DataTransfer).
   * <p><b>[한국어 설명]</b></p>
   * 파일 입력칸·붙여넣기·끌어 놓기(DataTransfer)에서 사진 파일만 고른다.
   *
   * @param {{files?: ArrayLike<File>}|null} source
   * @returns {File[]}
   */
  imageFiles(source) {
    const files = source && source.files ? Array.from(source.files) : [];
    return files.filter((file) => S2Image.isImage(file));
  },

  /**
   * Shrinks a photo to fit {@code maxSide} and re-encodes it as JPEG. Returns the original file when the browser cannot read it,
   * when it is a GIF, or when it is already a small JPEG/PNG.
   * <p><b>[한국어 설명]</b></p>
   * 사진을 긴 변 {@code maxSide} 안으로 줄여 JPEG 로 다시 저장한다. 브라우저가 읽지 못하는 형식·GIF·이미 작은 JPEG/PNG 는
   * 원본을 그대로 돌려준다. 투명한 부분은 흰색이 된다. 사진의 회전 정보(EXIF)는 브라우저가 적용한 방향 그대로 그린다.
   *
   * @param {File} file
   * @param {{maxSide?: number, quality?: number, keepUnder?: number, maxBytes?: number}} [options]
   *   maxBytes: 결과가 이보다 크면 품질을 0.75, 0.65 로 낮춰 다시 저장한다(그래도 크면 가장 작은 결과). 0 이면 하지 않는다
   * @returns {Promise<File>} 줄인 파일(이름 확장자 .jpg) 또는 원본
   */
  async shrink(file, options) {
    const opts = Object.assign({}, DEFAULTS, options);
    if (!S2Image.isImage(file) || KEEP_AS_IS.test(file.type || '') || typeof document === 'undefined') return file;
    let image;
    try {
      image = await load(file);
    } catch (e) {
      return file; // 브라우저가 못 읽는 형식(안드로이드 크롬의 HEIC 등) — 서버가 판단한다
    }
    const width = image.naturalWidth;
    const height = image.naturalHeight;
    if (!width || !height) return file;
    const scale = Math.min(1, opts.maxSide / Math.max(width, height));
    const webSafe = WEB_SAFE.test(file.type || '');
    if (scale === 1 && webSafe && file.size <= opts.keepUnder) return file;

    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(width * scale));
    canvas.height = Math.max(1, Math.round(height * scale));
    const context = canvas.getContext('2d');
    if (!context) return file;
    context.fillStyle = '#fff'; // JPEG 는 투명이 없으므로 흰 바탕
    context.fillRect(0, 0, canvas.width, canvas.height);
    context.imageSmoothingQuality = 'high';
    context.drawImage(image, 0, 0, canvas.width, canvas.height);
    const encode = (quality) => new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', quality));
    let blob = await encode(opts.quality);
    for (const quality of FALLBACK_QUALITIES) {
      if (!blob || !opts.maxBytes || blob.size <= opts.maxBytes || quality >= opts.quality) break;
      const smaller = await encode(quality);
      if (smaller && smaller.size < blob.size) blob = smaller;
    }
    if (!blob || (scale === 1 && webSafe && blob.size >= file.size)) return file;
    return new File([blob], S2Image.jpegName(file.name), { type: 'image/jpeg', lastModified: file.lastModified || Date.now() });
  },

  /**
   * File name with the extension replaced by {@code .jpg}.
   * <p><b>[한국어 설명]</b></p>
   * 확장자를 {@code .jpg} 로 바꾼 파일 이름. 이름이 없으면 {@code image.jpg}.
   *
   * @param {string} [name]
   * @returns {string}
   */
  jpegName(name) {
    const base = (name || '').replace(/\.[^./\\]*$/, '');
    return (base || 'image') + '.jpg';
  }
};

/* <img> 로 읽는다 — 크롬 81·사파리 13.1 부터 회전 정보(EXIF)를 적용해 그린다(createImageBitmap 은 브라우저마다 달라 쓰지 않음) */
function load(file) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const image = new Image();
    image.onload = () => {
      URL.revokeObjectURL(url);
      resolve(image);
    };
    image.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error('Cannot decode image: ' + (file.name || '')));
    };
    image.src = url;
  });
}
