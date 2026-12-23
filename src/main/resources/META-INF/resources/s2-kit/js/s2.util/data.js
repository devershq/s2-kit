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
import { S2Util } from '../s2.util.js';

/*
 * s2.util.js 의 내부 조각 — 데이터 변환: JSON·FormData·쿼리 문자열·Base64.
 * 화면에서는 이 파일이 아니라 s2.util.js 의 S2Util 을 불러 쓴다(이 파일은 s2.util.js 가 S2Util 에 합친다).
 * S2Util 은 함수가 불릴 때만 쓴다: 이 파일이 실행되는 시점에는 아직 만들어지지 않았다.
 */

export const dataPart = {
  /**
   * 주어진 데이터가 유효한 JSON 문자열이거나, JSON 객체/배열인지 확인한다.
   * (HTMLFormElement와 같이 JSON으로 변환할 수 없는 일부 객체는 제외)
   *
   * @param {*} data 검증할 데이터
   * @returns {boolean} 데이터가 유효한 JSON 문자열이거나 객체/배열이면 true, 아니면 false.
   */
  isJSON(data) {
    if (!data || Object.prototype.toString.call(data) === '[object HTMLFormElement]') {
      return false;
    } else {
      try {
        let jsonString = data;
        if (typeof jsonString !== 'string') {
          jsonString = JSON.stringify(jsonString);
        }
        JSON.parse(jsonString);
        return true;
      } catch {
        return false;
      }
    }
  },
  /**
   * 주어진 데이터가 유효한 배열인지 확인한다.
   * (null 또는 undefined를 안전하게 처리)
   *
   * @param {*} data - 검증할 데이터.
   * @returns {boolean} - 데이터가 배열이면 true, 아니면 false.
   */
  isArray(data) {
    return data && Array.isArray(data);
  },
  /**
   * 주어진 데이터의 정확한 자바스크립트 데이터 유형을 추론하여 반환한다.
   * 원시 타입 외에도 jQuery 객체, DOM 요소, JSON 객체/문자열 등 복합적인 타입을 상세하게 구분한다.
   *
   * @param {*} data - 유형을 확인할 데이터.
   * @returns {{type: string, detailType: string}} - 데이터의 주 유형(type)과 상세 유형(detailType)을 담은 객체.
   * * @example
   * S2Util.getDataType({a:1});        // {type: 'json', detailType: 'object'}
   * S2Util.getDataType('{"a":1}');    // {type: 'json', detailType: 'string'}
   * S2Util.getDataType(document.body);// {type: 'object', detailType: ''} (일반 DOM 요소는 object로 간주)
   * S2Util.getDataType(function(){}); // {type: 'function', detailType: ''}
   */
  s2DataType(data) {
    let type = '';
    let detailType = '';

    if (data != null) {
      try {
        // Object.prototype.toString.call 로 클래스명을 확인할 때 [object Function]으로 구분하므로 먼저 확인한다.
        if (data instanceof window.jQuery) {
          type = 'jquery';
        }
      } catch {
        // jQuery 객체가 없다면 오류가 발생하여 확인할 수 없음
        type = '';
      }

      if (!type) {
        try {
          const className = Object.prototype.toString.call(data);
          switch (className) {
            case '[object Undefined]':
              type = 'undefined';
              break;
            case '[object Null]':
              type = 'null';
              break;
            case '[object Window]':
              type = 'window';
              break;
            case '[object HTMLDocument]':
              type = 'document';
              break;
            case '[object HTMLFormElement]':
              type = 'form';
              break;
            case '[object FormData]':
              type = 'formData';
              break;
            case '[object Function]':
              type = 'function';
              break;
            case '[object Array]':
              type = 'array';
              break;
            case '[object Boolean]':
              type = 'boolean';
              break;
            case '[object Number]':
              type = 'number';
              break;
            case '[object Object]':
            case '[object String]':
              detailType = typeof data;

              try {
                let chkData = null;

                if (detailType === 'object') {
                  // JSON 객체로 추정하며 JSON.parse 까지 성공하면 JSON 객체로 확정 {type: 'json', detailType: 'object'}
                  chkData = JSON.stringify(data);
                } else if (detailType === 'string') {
                  // JSON 문자열로 추정하며 JSON.parse 까지 성공하면 JSON 문자열로 확정 {type: 'json', detailType: 'string'}
                  chkData = data;
                }

                if (chkData) {
                  // JSON.parse 가 성공하면 JSON 타입이다.
                  JSON.parse(chkData);
                  type = 'json';
                }
              } catch {
                // JSON.parse 가 실패하면 detailType 이(typeof 값) type 이 되고 detailType 은 초기화 한다.
                type = detailType;
                detailType = '';
              }
              break;
          }
        } catch {
          type = '';
        }
      }
    }

    return {
      type: type ? type : typeof data,
      detailType: type ? detailType : ''
    };
  },
  /**
   * 주어진 매개변수가 HTML 폼 데이터(FormData) 객체인지 확인한다.
   *
   * @param {*} param - 검사할 대상 매개변수.
   * @returns {boolean} - 매개변수가 FormData 객체이면 true, 아니면 false.
   *
   * @example
   * const data = new FormData();
   * S2Util.isFormData(data); // true 반환
   * S2Util.isFormData({});   // false 반환
   */
  isFormData(param) {
    return param instanceof FormData;
  },
  /**
   * 주어진 HTML 폼(form) 요소의 모든 입력 필드 값을 읽어 JSON 객체로 직렬화하여 반환한다.
   * 폼이 유효한 DOM Form Element인 경우에만 작동하며, 내부적으로 FormData와 S2Util.formDataToJson을 사용한다.
   *
   * @param {HTMLFormElement} form - 직렬화할 대상 폼 DOM 요소.
   * @returns {object} - 폼 필드들이 키-값 쌍으로 포함된 JSON 객체. 폼이 유효하지 않으면 빈 객체({})를 반환한다.
   *
   * @requires S2Util.formDataToJson
   *
   * @example
   * <form id="dataForm"><input name="id" value="user123"></form>
   * const formElement = document.getElementById('dataForm');
   * S2Util.serializeFormToJson(formElement); // {id: 'user123'} 반환
   */
  serializeFormToJson(form) {
    if (form && form.nodeName === 'FORM') {
      return S2Util.formDataToJson(new FormData(form));
    }
    return {};
  },
  /**
   * FormData 객체(폼 데이터를 key/value 쌍으로 가진 객체)를 일반 JSON 객체로 변환한다.
   * 동일한 key(name)을 가진 필드가 여러 개 있을 경우 (예: 체크박스), 해당 key의 value를 배열로 묶어 처리한다.
   *
   * @param {FormData} formData - 변환할 대상 FormData 객체.
   * @returns {object} - FormData의 내용이 변환된 JSON 객체. 유효한 FormData가 아니면 빈 객체({})를 반환한다.
   *
   * @requires S2Util.isFormData
   *
   * @example
   * FormData에 {id: 'u1', role: 'admin', role: 'user'}가 있다면
   * const json = S2Util.formDataToJson(formData);
   * {id: 'u1', role: ['admin', 'user']} 반환
   */
  formDataToJson(formData) {
    return S2Util.isFormData(formData) ? S2Util._entriesToJson(formData) : {};
  },
  /**
   * @private
   * FormData·URLSearchParams 의 항목을 객체로 바꾼다. 같은 키가 여러 번 나오면 배열로 묶는다(빈 문자열도 값으로 센다).
   * @param {FormData|URLSearchParams} entries 변환할 항목
   * @returns {object} 변환된 객체
   */
  _entriesToJson(entries) {
    const json = {};
    entries.forEach((value, key) => {
      if (Object.prototype.hasOwnProperty.call(json, key)) {
        if (!Array.isArray(json[key])) json[key] = [json[key]];
        json[key].push(value);
      } else {
        json[key] = value;
      }
    });
    return json;
  },
  /**
   * 주어진 JSON 객체 또는 JSON 문자열을 FormData 객체로 변환한다.
   * JSON 값이 배열일 경우, FormData에 동일한 키(name)로 값을 반복하여 추가함으로써 멀티 파트 데이터 형식에 대응한다.
   * null·undefined 는 넣지 않는다 (넣으면 'null'·'undefined' 라는 글자로 전송됨).
   *
   * @param {object|string} json - FormData로 변환할 대상 JSON 객체 또는 JSON 문자열.
   * @returns {FormData} - 변환된 FormData 객체. 유효한 JSON이 아니거나 변환에 실패하면 빈 FormData 객체를 반환한다.
   *
   * @requires S2Util.isJSON
   *
   * @example
   * JSON 객체 예시
   * const json = {id: 'user1', roles: ['admin', 'user']};
   * const formData = S2Util.jsonToFormData(json);
   * formData는 'id=user1', 'roles=admin', 'roles=user'를 포함한다.
   */
  jsonToFormData(json) {
    const formData = new FormData();
    let parsedJson = json;
    if (S2Util.isJSON(json)) {
      if (typeof json === 'string') {
        parsedJson = JSON.parse(json);
      }

      for (const [key, value] of Object.entries(parsedJson)) {
        (Array.isArray(value) ? value : [value]).forEach((item) => {
          if (item !== null && item !== undefined) {
            formData.append(key, item);
          }
        });
      }
    }
    return formData;
  },
  /**
   * 주어진 문자열이 유효한 쿼리 문자열 형식(예: 'a=1&b=2' 또는 '?a=1&b=2')인지 확인한다.
   * 내부적으로 URLSearchParams를 사용하여 실제 쿼리 매개변수로 파싱될 수 있는지 검증한다.
   *
   * @param {string} param - 검사할 대상 문자열.
   * @returns {boolean} - 유효한 쿼리 매개변수가 포함되어 있으면 true, 아니면 false.
   *
   * @example
   * S2Util.isQueryString('a=1&b=2');      // true 반환
   * S2Util.isQueryString('?name=gemini'); // true 반환
   * S2Util.isQueryString('a&b=');         // (파싱 결과에 따라) true 반환
   * S2Util.isQueryString('invalid string'); // false 반환 (에러 발생 혹은 파싱 결과 없음)
   */
  isQueryString(param) {
    try {
      const query = param.startsWith('?') ? param : `?${param}`;
      const params = new URLSearchParams(query);
      return params.toString().length > 0;
    } catch {
      return false;
    }
  },
  /**
   * 주어진 쿼리 문자열에서 특정 키(key)에 해당하는 값을 가져온다.
   * 쿼리 문자열은 '?'로 시작해도 되고 생략되어도 상관없다.
   * 값이 없을 경우 빈 문자열('')을, 값이 하나일 경우 해당 문자열을, 값이 두 개 이상일 경우 문자열 배열을 반환한다.
   *
   * @param {string} queryString - 파싱할 쿼리 문자열 (예: 'a=1&b=2' 또는 '?a=1&b=2').
   * @param {string} key - 가져오려는 값의 키 이름.
   * @returns {string|string[]|string} - 키에 해당하는 값. (값이 없으면 빈 문자열, 하나면 문자열, 여러 개면 배열)
   *
   * @example
   * S2Util.getQueryStringParameter('a=1&b=2', 'a');      // '1' 반환
   * S2Util.getQueryStringParameter('a=1&a=2&c=3', 'a');  // ['1', '2'] 반환
   * S2Util.getQueryStringParameter('a=1', 'b');          // '' 반환
   */
  getQueryStringParameter(queryString, key) {
    if (!queryString || !key) {
      return queryString;
    }

    const cleanQuery = queryString.startsWith('?') ? queryString.slice(1) : queryString;
    const params = new URLSearchParams(cleanQuery);
    const values = params.getAll(key); // 모든 값 배열로 가져오기

    if (values.length === 0) return ''; // 값 없으면 빈 문자열
    if (values.length === 1) return values[0]; // 값이 하나면 문자열 반환
    return values; // 값이 두 개 이상이면 배열 반환
  },
  /**
   * 주어진 쿼리 문자열에서 특정 키(key)와 그에 해당하는 모든 값을 제거한다.
   * 쿼리 문자열의 시작에 '?'가 있어도 상관없다. 제거 후에는 '?' 없이 순수한 쿼리 문자열만 반환한다.
   *
   * @param {string} queryString - 매개변수를 제거할 원본 쿼리 문자열 (예: 'a=1&b=2&a=3').
   * @param {string} key - 제거하려는 대상 매개변수의 키 이름.
   * @returns {string} - 키가 제거된 새로운 쿼리 문자열. (예: 'b=2')
   *
   * @example
   * S2Util.removeQueryStringParameter('?page=1&id=10&page=2', 'page'); // 'id=10' 반환
   * S2Util.removeQueryStringParameter('a=1&b=2', 'c'); // 'a=1&b=2' 반환
   */
  removeQueryStringParameter(queryString, key) {
    if (!queryString) {
      return queryString;
    }

    const params = new URLSearchParams(
      queryString.startsWith('?') ? queryString.slice(1) : queryString
    );
    params.delete(key);
    return params.toString();
  },
  /**
   * JSON 객체의 내용을 쿼리 문자열로 변환한다.
   * 선택적으로 기존 쿼리 문자열(또는 URL)과 병합할 수 있으며,
   * JSON에 동일한 키가 있으면 기존 쿼리 문자열의 값을 덮어쓴다.
   *
   * @param {object|string} paramJSON - 쿼리 문자열로 변환할 JSON 객체 또는 JSON 문자열.
   * @param {string} [paramQueryString] - 기존 URL, 기존 쿼리 문자열 또는 이 둘을 포함하는 문자열.
   * @returns {string} - 병합/변환된 새로운 URL 또는 쿼리 문자열.
   *
   * @requires S2Util.s2DataType
   *
   * @example
   * S2Util.jsonToQueryString({a: 1, b: 2}); // 'a=1&b=2'
   * S2Util.jsonToQueryString({a: 1, b: 2}, 'test.do'); // 'test.do?a=1&b=2'
   * S2Util.jsonToQueryString({a: 1, b: 2, x: 'z'}, 'test.do?wrong&x=y'); // 'test.do?wrong=&x=z&a=1&b=2'
   */
  jsonToQueryString(paramJSON, paramQueryString) {
    let vUrl = '';
    let vQueryString = '';
    let vJSONObject = {};
    let vHash = '';

    if (paramQueryString) {
      // '#' 뒤(해시)는 떼었다가 맨 끝에 다시 붙인다 (그대로 두면 매개변수가 해시 뒤에 붙어 서버로 가지 않음)
      const hashIdx = paramQueryString.indexOf('#');
      if (hashIdx > -1) {
        vHash = paramQueryString.substring(hashIdx);
        paramQueryString = paramQueryString.substring(0, hashIdx);
      }
      const qIdx = paramQueryString.indexOf('?');
      if (qIdx > -1) {
        // 기존 문자열에 ?가 포함되어 있다면 ?를 포함한 앞부분을 url 로 처리한다.
        vUrl = paramQueryString.substring(0, qIdx);

        const vCheckString = paramQueryString.substring(qIdx + 1);
        if (vCheckString) {
          if (vCheckString.indexOf('=') > -1) {
            // 기존 문자열이 쿼리문자열이라면 새로 추가할 매개변수와 중복 키값을 확인하기 위한 변수에 담는다.
            vQueryString = vCheckString;
          } else {
            // url 뒷부분의 문자열이 키와 값 쌍으로 되어 있지 않더라도 키와 값 쌍으로 처리하기 위해 JSON 객체에 추가한다.
            vJSONObject[vCheckString] = '';
          }
        }
      } else if (/^[^/;=]*=/.test(paramQueryString)) {
        // ('=' 앞에 '/' 나 ';' 가 있으면 쿼리가 아니라 경로다. 예: '/tag/a=b', '/list;jsessionid=1')
        // 기존 문자열이 쿼리문자열이라면 새로 추가할 매개변수와 중복 키값을 확인하기 위한 변수에 담는다.
        vQueryString = paramQueryString;
      } else {
        // 기존 문자열이 쿼리문자열이 아니고 앞서 url 이 없었다면 url 로 처리한다.
        vUrl = paramQueryString;
      }
    }

    if (vQueryString) {
      // 기존 문자열에 쿼리문자열이 있다면 중복된 키값이 있을때 덮어쓰기 위해 JSON 객체로 변환한다.(이후 이때 생성한 JSON 객체에 새로 추가할 키와 값을 추가한다.)
      const params = vQueryString.split('&');
      if (params && Array.isArray(params)) {
        for (const idx in params) {
          if (!params[idx]) {
            continue;
          }
          // 첫 '=' 에서만 나누고(값에 '=' 가 있을 수 있음, 예: base64), 인코딩을 풀어 두었다가 아래에서 다시 인코딩한다
          const eqIdx = params[idx].indexOf('=');
          const paramKey = S2Util._decodeQueryComponent(
            eqIdx > -1 ? params[idx].substring(0, eqIdx) : params[idx]
          );
          const paramValue =
            eqIdx > -1 ? S2Util._decodeQueryComponent(params[idx].substring(eqIdx + 1)) : '';
          const prevValue = Object.prototype.hasOwnProperty.call(vJSONObject, paramKey)
            ? vJSONObject[paramKey]
            : undefined;
          if (prevValue !== undefined) {
            if (!Array.isArray(prevValue)) {
              vJSONObject[paramKey] = [prevValue];
            }
            vJSONObject[paramKey].push(paramValue);
          } else {
            vJSONObject[paramKey] = paramValue;
          }
        }
      }
    }

    const paramJSONType = S2Util.s2DataType(paramJSON);
    if (paramJSONType.type === 'json') {
      const paramJSONObject =
        paramJSONType.detailType === 'string' ? JSON.parse(paramJSON) : paramJSON;

      if (Object.keys(vJSONObject).length > 0) {
        // 기존 쿼리문자열로 생성한 JSON 객체가 있다면 변환할 JSON 을 추가하여 둘사이에 중복된 키값을 제거한다.
        for (const key in paramJSONObject) {
          const value = paramJSONObject[key];
          if (value !== undefined && value !== null) {
            vJSONObject[key] = value;
          }
        }
      } else {
        vJSONObject = paramJSONObject;
      }
    }

    let resultQueryString = '';
    for (const key in vJSONObject) {
      const valueArr = Array.isArray(vJSONObject[key]) ? vJSONObject[key] : [vJSONObject[key]];
      for (const idx in valueArr) {
        const value = valueArr[idx];
        // 0·false 는 보내고 null·undefined·빈 문자열만 뺀다. 키와 값은 인코딩한다 (그대로 두면 '&'·'#'·'+'·'=' 가 든
        // 값이 다른 매개변수로 쪼개지거나 잘리거나 공백이 됨)
        if (value !== undefined && value !== null && value !== '') {
          if (resultQueryString) {
            resultQueryString += '&';
          }
          resultQueryString += `${encodeURIComponent(key)}=${encodeURIComponent(value)}`;
        }
      }
    }
    return vUrl + (vUrl && resultQueryString ? '?' : '') + resultQueryString + vHash;
  },
  /**
   * @private
   * 쿼리 문자열의 한 부분을 푼다 ('+' 는 공백). 잘못된 인코딩이면 그대로 둔다.
   * @param {string} part 풀 문자열
   * @returns {string} 푼 문자열
   */
  _decodeQueryComponent(part) {
    try {
      return decodeURIComponent(part.replace(/\+/g, ' '));
    } catch {
      return part;
    }
  },
  /**
   * 쿼리 문자열(예: 'key1=value1&key2=value2')을 JSON 객체로 변환한다.
   * 쿼리 문자열의 시작에 '?'는 있어도 되고 없어도 된다.
   * 키와 값의 인코딩은 풀어서 돌려준다. '=' 가 없는 키(예: 'key')의 값은 null, 빈 값(예: 'key=')은 빈 문자열이다.
   * 같은 키가 여러 번 나오면 formDataToJson 처럼 배열로 묶는다.
   *
   * @param {string} paramQueryString - JSON 객체로 변환할 쿼리 문자열.
   * @returns {object} - 쿼리 문자열이 변환된 JSON 객체. 유효하지 않은 입력은 빈 객체({})를 반환한다.
   *
   * @example
   * S2Util.queryStringToJson('a=1&b=2');      // {a: '1', b: '2'} 반환
   * S2Util.queryStringToJson('?name=%ED%99%8D&key=&flag'); // {name: '홍', key: '', flag: null} 반환
   * S2Util.queryStringToJson('a=1&a=2');      // {a: ['1', '2']} 반환
   */
  queryStringToJson(paramQueryString) {
    const result = {};
    if (paramQueryString && typeof paramQueryString == 'string') {
      const query = paramQueryString.startsWith('?') ? paramQueryString.slice(1) : paramQueryString;
      const params = query.split('&');
      for (const idx in params) {
        if (!params[idx]) {
          continue;
        }
        // 첫 '=' 에서만 나눈다 (값에 '=' 가 있을 수 있음)
        const eqIdx = params[idx].indexOf('=');
        const key = S2Util._decodeQueryComponent(
          eqIdx > -1 ? params[idx].substring(0, eqIdx) : params[idx]
        );
        const value = eqIdx > -1 ? S2Util._decodeQueryComponent(params[idx].substring(eqIdx + 1)) : null;
        if (Object.prototype.hasOwnProperty.call(result, key)) {
          if (!Array.isArray(result[key])) result[key] = [result[key]];
          result[key].push(value);
        } else {
          result[key] = value;
        }
      }
    }
    return result;
  },
  /**
   * 값 치환: 주어진 'value'가 null, undefined, 0, false, 빈 문자열('') 등의 falsy 값일 경우
   * 'defaultValue'로 치환하여 반환한다.
   *
   * @param {*} value - 치환할 대상 값.
   * @param {*} [defaultValue = ''] - value가 falsy일 경우 반환할 기본값. 기본값은 빈 문자열('')이다.
   * @returns {*} - value가 truthy이면 value를, falsy이면 defaultValue를 반환한다.
   *
   * @example
   * S2Util.cast('hello', 'default'); // 'hello' 반환
   * S2Util.cast(null, 'default');    // 'default' 반환
   * S2Util.cast(0, 100);             // 100 반환 (0은 falsy)
   * S2Util.cast(undefined);          // '' 반환 (기본값)
   */
  cast(value, defaultValue = '') {
    return value ? value : defaultValue;
  },
  /**
   * Base64로 인코딩된 문자열을 ArrayBuffer 형태의 바이너리 데이터로 변환한다.
   * 이 함수는 일반적으로 파일 다운로드 또는 Blob 생성 시 필요하다.
   *
   * @param {string} base64 - Base64 인코딩된 문자열. (예: 'SGVsbG8gV29ybGQ=')
   * @returns {ArrayBuffer} - 변환된 ArrayBuffer 바이너리 데이터.
   *
   * @example
   * const base64String = 'SGVsbG8gV29ybGQ='; // "Hello World"
   * const arrayBuffer = S2Util.base64ToArrayBuffer(base64String);
   * arrayBuffer는 이제 11바이트의 ArrayBuffer 객체가 된다.
   */
  base64ToArrayBuffer(base64) {
    const binaryString = atob(base64);
    const bytes = new Uint8Array(binaryString.length);
    for (let i = 0; i < binaryString.length; i++) {
      bytes[i] = binaryString.charCodeAt(i);
    }
    return bytes.buffer;
  },
  /**
   * Base64 인코딩된 문자열을 파일명과 파일 타입을 지정하여 File 객체로 변환한다.
   * File 객체는 주로 폼 데이터(FormData)를 통해 서버로 파일을 전송할 때 사용된다.
   *
   * @param {string} base64 - Base64 인코딩된 파일 데이터 문자열. (Data URL에서 헤더(data:type/subtype;base64,)를 제외한 부분)
   * @param {string} fileName - 생성될 File 객체의 파일명.
   * @param {string} fileType - 생성될 File 객체의 MIME 타입 (예: 'image/png', 'application/pdf').
   * @returns {File} - 생성된 File 객체.
   *
   * @requires S2Util.base64ToArrayBuffer
   *
   * @example
   * const base64Data = 'iVBORw0KGgoAAAANSUhEUgA...';
   * const file = S2Util.base64ToFile(base64Data, 'image.png', 'image/png');
   * file은 File 객체로, FormData에 추가하여 업로드할 수 있다.
   */
  base64ToFile(base64, fileName, fileType) {
    return new File([S2Util.base64ToArrayBuffer(base64)], fileName, { type: fileType });
  },
  /**
   * Base64 인코딩된 문자열을 File 객체를 거쳐 Blob 객체로 변환하고, 파일 이름과 Blob 객체를 포함하는 JSON 객체를 반환한다.
   * Blob 객체는 주로 이미지 미리보기 또는 파일 다운로드를 위해 클라이언트 측 메모리에서 바이너리 데이터를 처리할 때 사용된다.
   *
   * @param {string} base64 - Base64 인코딩된 파일 데이터 문자열.
   * @param {string} fileName - 생성될 Blob에 연관된 파일명.
   * @param {string} fileType - 생성될 Blob의 MIME 타입 (예: 'image/jpeg').
   * @returns {{name: string, blob: Blob}} - 파일 이름(name)과 Blob 객체(blob)를 포함하는 객체.
   *
   * @requires S2Util.base64ToFile
   *
   * @example
   * const base64 = 'iVBORw0KGgoAAAA...';
   * const result = S2Util.base64ToBlob(base64, 'myImage.jpg', 'image/jpeg');
   * // result는 {name: 'myImage.jpg', blob: Blob} 형태가 된다.
   */
  base64ToBlob(base64, fileName, fileType) {
    const file = S2Util.base64ToFile(base64, fileName, fileType);
    return {
      name: file.name,
      blob: new Blob([file], { type: file.type })
    };
  },
  /**
   * URL 및 파일 이름 안전 Base64(Base64URL) 문자열을 Uint8Array 형태의 바이너리 데이터로 변환한다.
   * Base64URL 형식의 문자열은 일반 Base64와 달리 '+', '/' 대신 '-', '_'를 사용하며, 패딩이 생략될 수 있다.
   *
   * @param {string} base64String - 변환할 Base64URL 문자열. (패딩이 생략되어 있을 수 있음)
   * @returns {Uint8Array} - 변환된 Uint8Array 바이너리 데이터.
   *
   * @example
   * const urlBase64 = 'some-safe-string';
   * const byteArray = S2Util.urlBase64ToUint8Array(urlBase64);
   */
  urlBase64ToUint8Array(base64String) {
    const padding = '='.repeat((4 - (base64String.length % 4)) % 4);
    const base64 = (base64String + padding).replace(/-/g, '+').replace(/_/g, '/');

    const rawData = window.atob(base64);
    const outputArray = new Uint8Array(rawData.length);

    for (let i = 0; i < rawData.length; ++i) {
      outputArray[i] = rawData.charCodeAt(i);
    }
    return outputArray;
  }
};
