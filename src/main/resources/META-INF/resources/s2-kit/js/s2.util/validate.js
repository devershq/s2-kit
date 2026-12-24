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
import { S2Date } from '../s2.date.js';
import { S2Util } from '../s2.util.js';

/*
 * s2.util.js 의 내부 조각 — HTML 속성 기반 폼 검증(@deprecated — S2Validator 를 쓴다).
 * 화면에서는 이 파일이 아니라 s2.util.js 의 S2Util 을 불러 쓴다(이 파일은 s2.util.js 가 S2Util 에 합친다).
 * S2Util 은 함수가 불릴 때만 쓴다: 이 파일이 실행되는 시점에는 아직 만들어지지 않았다.
 */

export const validatePart = {
  /**
   * 주어진 폼(form) 요소의 모든 입력 필드에 설정된 HTML 속성(required, length, dataType, mask 등)을 기반으로 유효성 검사를 수행한다.
   *
   * @deprecated 서버와 같은 규칙으로 검증하려면 s2-validator 의 `S2Validator`(s2.validator.js)를 사용한다. 이 함수는 HTML 속성 기반
   * 검증으로, 서버 규칙과 연결되지 않는다. 기존 화면 호환을 위해 남겨 둔다.
   * 유효성 검사에서 문제가 발견되면 false를 반환하고, 오류 메시지 배열을 S2Util.alert를 통해 사용자에게 보여준다.
   *
   * @param {string|HTMLFormElement} form - 검사할 폼을 나타내는 CSS 선택자 문자열 또는 실제 form DOM 요소.
   * @returns {boolean} - 폼의 모든 필드가 유효하면 true, 하나라도 유효하지 않으면 false.
   *
   * @requires S2Date
   * @requires S2Util.setFormErrorMessage
   * @requires S2Util.alert
   *
   * @example
   * S2Util.validate('#myForm'); // myForm ID를 가진 폼 검사
   * S2Util.validate(document.getElementById('myForm')); // 폼 요소 직접 전달
   */
  validate(form) {
    // Form element 가져오기
    const formElement = typeof form === 'string' ? document.querySelector(form) : form;
    let valid = true;
    const messageArr = [];

    if (formElement) {
      // 조사 자동 선택 헬퍼: title에 appendJosa를 적용하고 suffix를 자연스럽게 결합한다.
      const _josa = (title, josa, suffix) => {
        if (!title) return (suffix || '').replace(/^은\(는\)/, '').trim(); // 이름이 없으면 조사도 뺀다
        if (!suffix) return title;
        if (!/[가-힣]/.test(suffix)) {
          return `${title}${suffix.startsWith(' ') ? suffix : ' ' + suffix}`;
        }
        const cleanSuffix = suffix.replace(/^(?:은\(는\)|이\(가\)|을\(를\)|\(으\)로)\s*/, ' ');
        return `${S2Util.appendJosa(title, josa)}${cleanSuffix}`;
      };
      const errMsaSuf1 = window.g_errMsaSuf1 || '은(는) 필수 항목입니다.';
      const errMsaSuf2 = window.g_errMsaSuf2 || '은(는) 유효하지 않은 값입니다.';

      formElement.querySelectorAll(`[data-form-error]`).forEach((element) => {
        element.textContent = '';
      });

      // 모든 input, select, textarea 요소 선택
      const elements = formElement.querySelectorAll('input, select, textarea');

      elements.forEach((element) => {
        // no-validate="true" 상위 요소 확인
        if (element.closest('[no-validate="true"]')) {
          return;
        }

        const checkList = [];

        if (element.hasAttribute('required')) checkList.push('required');
        if (element.hasAttribute('length')) checkList.push('length');
        if (element.hasAttribute('maxlength')) checkList.push('maxlength');
        if (element.hasAttribute('minlength')) checkList.push('minlength');
        if (element.hasAttribute('minValue')) checkList.push('minValue');
        if (element.hasAttribute('mask')) checkList.push('mask');
        if (element.hasAttribute('dataType')) checkList.push('dataType');
        if (element.hasAttribute('group')) checkList.push('group');

        if (checkList.length > 0) {
          for (const check of checkList) {
            const type = element.type;
            const datepickerElement = formElement.querySelector(
              `.datepicker[name="${element.getAttribute('name')}_text"]`
            );
            const title =
              element.getAttribute('title') ||
              (datepickerElement && datepickerElement.getAttribute('title'));
            let checkValid = true;
            let checkMessage = '';

            switch (check) {
              case 'required':
                if (type === 'checkbox') {
                  const checkedBoxes = formElement.querySelectorAll(
                    `[type=checkbox][name="${element.name}"]:checked`
                  );
                  if (checkedBoxes.length === 0) {
                    checkValid = false;
                  }
                } else if (type === 'radio') {
                  const checkedRadios = formElement.querySelectorAll(
                    `[type=radio][name="${element.name}"]:checked`
                  );
                  if (checkedRadios.length === 0) {
                    checkValid = false;
                  }
                } else if (!element.value.trim()) {
                  checkValid = false;
                }

                if (!checkValid) {
                  valid = false;
                  checkMessage = _josa(title, '은', errMsaSuf1);
                  S2Util.setFormErrorMessage(
                    checkMessage,
                    formElement.querySelector(`[data-form-error="${element.name}"]`),
                    messageArr
                  );
                }
                break;

              case 'length':
              case 'maxlength':
              case 'minlength': {
                const length = Number(element.getAttribute(check).replace(/[^0-9]/g, ''));
                if (length) {
                  if (type === 'checkbox') {
                    const checkedCount = formElement.querySelectorAll(
                      `[type=checkbox][name="${element.name}"]:checked`
                    ).length;
                    if (check === 'length' && length !== checkedCount) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}개를 선택해야 합니다.`);
                    } else if (check === 'maxlength' && length < checkedCount) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}개를 초과할 수 없습니다.`);
                    } else if (check === 'minlength' && length > checkedCount) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}개 미만일 수 없습니다.`);
                    }
                  } else {
                    const valueLength = element.value.trim().length;
                    if (valueLength === 0) {
                      // 빈 값은 required 가 맡는다 (선택 입력칸을 비워 둘 수 있게)
                    } else if (check === 'length' && length !== valueLength) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}자리를 입력해야 합니다.`);
                    } else if (check === 'maxlength' && length < valueLength) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}자리를 초과할 수 없습니다.`);
                    } else if (check === 'minlength' && length > valueLength) {
                      checkValid = false;
                      checkMessage = _josa(title, '은', ` ${length}자리 미만일 수 없습니다.`);
                    }
                  }

                  if (!checkValid) {
                    valid = false;
                    S2Util.setFormErrorMessage(
                      checkMessage,
                      formElement.querySelector(`[data-form-error="${element.name}"]`),
                      messageArr
                    );
                  }
                }
                break;
              }

              case 'minValue': {
                // 0·음수·소수·쉼표 표기를 받는다 (예전에는 숫자만 남겨 0 이면 검사하지 않고 '-5' 를 5 로 읽었다)
                const minValueText = String(element.getAttribute(check) || '').replace(/,/g, '').trim();
                const minValue = minValueText === '' ? NaN : Number(minValueText);
                if (!isNaN(minValue)) {
                  let value = '$undefined';

                  switch (type) {
                    case 'checkbox':
                      break;
                    case 'radio': {
                      const checkedRadio = formElement.querySelector(
                        `[type=radio][name="${element.name}"]:checked`
                      );
                      if (checkedRadio) value = checkedRadio.value;
                      break;
                    }
                    default:
                      value = element.value;
                      break;
                  }

                  // 빈 값은 required 가 맡는다. 숫자로 바꿔 비교하고, 숫자가 아니면 최솟값을 만족하지 못한 것으로 본다
                  const valueText = value === '$undefined' ? '' : String(value).replace(/,/g, '').trim();
                  const numberValue = Number(valueText);
                  if (valueText !== '' && (isNaN(numberValue) || numberValue < minValue)) {
                    valid = false;
                    checkMessage = _josa(title, '은', ` ${minValue}보다 적을수 없습니다.`);
                    S2Util.setFormErrorMessage(
                      checkMessage,
                      formElement.querySelector(`[data-form-error="${element.name}"]`),
                      messageArr
                    );
                  }
                }
                break;
              }
              case 'mask': {
                const value = element.value;
                let mask = element.getAttribute(check);

                switch (mask) {
                  case 'CHK_NUMBER':
                    mask = /^[0-9]*$/;
                    break;
                  case 'CHK_TEXT_INTACT':
                    // 텍스트(숫자/특문 제외)
                    mask = /^[가-힣a-zA-Z]*$/;
                    break;
                  case 'CHK_TEXT_COMBINE':
                    // 특수문자 제외 텍스트
                    // eslint-disable-next-line no-useless-escape
                    mask = /^[가-힣a-zA-Z0-9\s\-\(\)\,\.]*$/;
                    break;
                  case 'CHK_MPHONE_NO':
                    // 휴대전화번호
                    mask = /^01([016789]?)[-]([0-9]{3,4})[-]([0-9]{4})$/;
                    break;
                  case 'CHK_TEL_NO':
                    // 전화번호
                    mask = /^([0-9]{2,4})[-]([0-9]{3,4})[-]([0-9]{3,4})$/;
                    break;
                  case 'CHK_FAX_NO':
                    // 팩스번호
                    mask = /^([0-9])*[-]([0-9])*[-]([0-9])*$/;
                    break;
                  case 'CHK_LOGIN_ID':
                    // 로그인 ID
                    mask = /^[a-zA-Z0-9]*$/;
                    break;
                  case 'CHK_PASSWORD':
                    // 비밀번호
                    mask = /^(?=.*[0-9])(?=.*[!@#$%^&*])(?=.*[a-zA-Z]).{9,16}$/;
                    break;
                  case 'CHK_PASSWORD_ANSWR':
                    // 비밀번호 찾기 질문 답변
                    mask = /^[가-힣a-zA-Z0-9\s]*$/;
                    break;
                  case 'CHK_EMAIL':
                    // 이메일 (4자 이상 도메인(.info 등)과 name+tag 형식도 허용)
                    mask = /^[\w.+-]+@[\w-]+(\.[\w-]+)*\.[A-Za-z]{2,}$/;
                    break;
                  default:
                    // 직접 쓴 정규식 문자열. 정규식이 아니거나 없는 CHK_ 이름이면 검사하지 않는다
                    if (mask) {
                      try {
                        if (mask.startsWith('CHK_')) {
                          throw new Error('unknown mask name');
                        }
                        mask = new RegExp(mask);
                      } catch (e) {
                        console.warn(`S2Util.validate: mask '${mask}' 를 쓸 수 없어 검사하지 않습니다.`, e);
                        mask = null;
                      }
                    }
                    break;
                }

                if (mask) {
                  if (value && !mask.test(value)) {
                    valid = false;
                    checkMessage = title ? `[${title}]${errMsaSuf2}` : _josa('', '', errMsaSuf2);
                    S2Util.setFormErrorMessage(
                      checkMessage,
                      formElement.querySelector(`[data-form-error="${element.name}"]`),
                      messageArr
                    );
                  }
                }
                break;
              }
              case 'dataType': {
                const dataTypeInfo = String(element.getAttribute(check)).split(':');
                const dataType = dataTypeInfo[0];

                switch (dataType) {
                  case 'date':
                    switch (type) {
                      case 'checkbox':
                        break;
                      case 'radio':
                        break;
                      default: {
                        const startDateVal = element.value;
                        if (!startDateVal.trim()) {
                          break; // 비어있으면 required가 처리
                        }

                        const startDateString = String(startDateVal).replace(/[^0-9]/g, '');
                        let s2StartDate;
                        let errMsg = '';

                        // 길이에 따라 S2Date 객체 생성
                        if (startDateString.length === 8) {
                          s2StartDate = S2Date(startDateString, 'YYYYMMDD');
                        } else if (startDateString.length === 6) {
                          s2StartDate = S2Date(startDateString, 'YYYYMM');
                        } else {
                          s2StartDate = S2Date(null); // Invalid Date 객체 생성 (NaN)
                          errMsg = '날짜형식이 올바르지 않습니다.'; // 6자리 또는 8자리가 아님
                        }

                        // S2Date.isValid()로 오버플로우 등 모든 유효성 검사
                        if (errMsg === '' && !s2StartDate.isValid()) {
                          errMsg = '잘못된 날짜입니다.'; // 예: 20250230
                        }

                        if (errMsg) {
                          checkValid = false;
                          checkMessage = _josa(title, '은', ` ${errMsg}`);
                        } else {
                          // 날짜 범위 (start/end) 검사
                          if (dataTypeInfo[1] && dataTypeInfo[1].indexOf('start') === 0) {
                            const endDateElement = formElement.querySelector(
                              `[dataType="date:end${dataTypeInfo[1].replace('start', '')}"]`
                            );

                            if (endDateElement) {
                              const endDateValue = endDateElement.value;
                              const endDateString = String(endDateValue).replace(/[^0-9]/g, '');
                              let s2EndDate;

                              if (endDateString.length === 8)
                                s2EndDate = S2Date(endDateString, 'YYYYMMDD');
                              else if (endDateString.length === 6)
                                s2EndDate = S2Date(endDateString, 'YYYYMM');

                              // endDate가 비어있지 않고, (s2EndDate가 생성되었고) 유효하며, 시작일이 종료일보다 늦을 때
                              if (
                                endDateValue.trim() &&
                                s2EndDate &&
                                s2EndDate.isValid() &&
                                s2StartDate.toDate() > s2EndDate.toDate()
                              ) {
                                checkValid = false;
                                checkMessage = _josa(
                                  endDateElement.getAttribute('title'),
                                  '은',
                                  ` ${title || '시작일'}보다 빠를수 없습니다.`
                                );
                              }
                            }
                          }
                        }

                        if (!checkValid) {
                          valid = false;
                          S2Util.setFormErrorMessage(
                            checkMessage,
                            formElement.querySelector(`[data-form-error="${element.name}"]`),
                            messageArr
                          );
                        }
                        break;
                      }
                    }
                    break;
                }
                break;
              }
              case 'group': {
                let chkVal = element.value;
                let chkFlag = true;
                const groupNmList = String(element.getAttribute(check)).split(',');
                let emptyGroupNm = '';

                if (!chkVal) {
                  chkFlag = false;
                  emptyGroupNm = element.getAttribute('name');
                }

                for (const groupNm of groupNmList) {
                  const groupElement = formElement.querySelector(`[name="${groupNm}"]`);
                  const groupVal = groupElement ? groupElement.value : null;

                  if (groupVal) {
                    chkVal += groupVal;
                  } else if (!emptyGroupNm) {
                    chkFlag = false;
                    emptyGroupNm = groupNm;
                  }
                }

                if (chkVal && !chkFlag) {
                  valid = false;
                  const emptyElement = formElement.querySelector(`[name="${emptyGroupNm}"]`);
                  const emptyTitle = emptyElement && emptyElement.getAttribute('title');
                  checkMessage = emptyTitle ? `[${emptyTitle}] 항목을 입력해주세요.` : '항목을 입력해주세요.';
                  S2Util.setFormErrorMessage(
                    checkMessage,
                    formElement.querySelector(`[data-form-error="${element.name}"]`),
                    messageArr
                  );
                }
                break;
              }
            }
          }
        }
      });
    }

    if (!valid && messageArr.length) {
      // 같은 이름의 체크박스·라디오는 요소마다 검사되므로 같은 메시지가 여러 번 쌓인다
      S2Util.alert([...new Set(messageArr)].join('\n'));
    }

    return valid;
  },
  /**
   * 유효성 검사 오류 메시지를 처리한다.
   * 오류 메시지 출력 영역(errArea)이 있으면 그곳에 메시지를 직접 표시하고,
   * 없으면 오류 메시지를 배열(messageArr)에 추가하여 나중에 일괄 처리할 수 있도록 준비한다.
   *
   * @param {string} errMessage - 폼 유효성 검사 중 발생한 오류 메시지 문자열.
   * @param {HTMLElement} [errArea] - 오류 메시지를 직접 표시할 DOM 요소 (예: <span data-form-error="field_name"></span>).
   * @param {string[]} messageArr - 모든 오류 메시지를 수집할 배열.
   * @returns {void}
   *
   * @example
   * 1. 특정 영역에 오류 메시지 표시
   * const errorSpan = document.querySelector('[data-form-error="name"]');
   * S2Util.setFormErrorMessage('[이름]은(는) 필수 항목 입니다.', errorSpan, []);
   *
   * 2. 오류 메시지 배열에 추가 (errArea가 null이거나 없는 경우)
   * const allErrors = [];
   * S2Util.setFormErrorMessage('[제목]은(는) 필수 항목 입니다.', null, allErrors);
   * allErrors -> ['[제목]은(는) 필수 항목 입니다.']
   */
  setFormErrorMessage(errMessage, errArea, messageArr) {
    if (errMessage && Array.isArray(messageArr)) {
      if (errArea) {
        errArea.textContent = errMessage;
      } else {
        messageArr.push(errMessage);
      }
    }
  }
};
