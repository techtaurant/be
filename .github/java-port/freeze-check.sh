#!/usr/bin/env bash
#
# Kotlin → Java 포팅 PR의 동결 규칙을 검사한다.
#
# 포팅 PR은 "동작이 그대로다"를 기계적으로 보여 주기 위해 한쪽을 얼려 둔다.
# main을 옮기는 PR(java-port-1, java-port-2)은 테스트를 얼리고, 테스트를 옮기는 PR(java-port-3)은 main을 얼린다.
# 어느 규칙을 적용할지는 head 브랜치 이름으로 정하고, 그 밖의 브랜치는 검사 없이 통과시킨다.
#
# 작업 트리를 읽지 않고 git 객체만 비교하므로 어느 커밋이 체크아웃돼 있어도 결과가 같다.
#
# 사용법: freeze-check.sh <head 브랜치 이름> <base 커밋> <head 커밋>

set -euo pipefail

if [ "$#" -ne 3 ]; then
    echo "사용법: $0 <head 브랜치 이름> <base 커밋> <head 커밋>" >&2
    exit 2
fi

head_branch=$1
base_commit=$2
head_commit=$3

readonly SCRIPT_PATH='.github/java-port/freeze-check.sh'
readonly EXCEPTIONS_PATH='.github/java-port/freeze-exceptions.txt'
readonly SHIM_DIRECTORY='src/test/kotlin/javaportshim/'
readonly SHIM_PATH_PATTERN='^src/test/kotlin/javaportshim/.+\.kt$'
# 한 줄 전체가 import 문일 때만 import 줄로 본다. 뒤에 다른 문장을 붙인 줄은 본문 변경으로 취급한다.
readonly IMPORT_LINE_PATTERN='^import [A-Za-z0-9_.`*]+( as [A-Za-z0-9_`]+)?$'

freeze_mode=none
if [[ $head_branch =~ java-port-([0-9]+) ]]; then
    case "${BASH_REMATCH[1]}" in
        1 | 2) freeze_mode=test ;;
        3) freeze_mode=main ;;
    esac
fi

if [ "$freeze_mode" = none ]; then
    echo "동결 대상 브랜치가 아니므로 검사하지 않는다: ${head_branch}"
    exit 0
fi

# stacked PR이므로 기본 브랜치가 아니라 이 PR의 base에서 갈라진 지점부터 비교한다.
merge_base=$(git merge-base "$base_commit" "$head_commit")

violations=()
exemptions=()
exception_format_errors=()
declare -A exception_reasons=()

add_violation() {
    local file_path=$1
    local reason=$2
    violations+=("${file_path}: ${reason}")
    if [ "${GITHUB_ACTIONS:-}" = true ]; then
        echo "::error file=${file_path}::동결 위반: ${reason}"
    fi
}

# 예외 목록은 head 쪽 파일을 읽는다. 예외를 추가한 PR의 diff에 그 줄이 드러나야 리뷰어가 감사할 수 있다.
load_exceptions() {
    local exceptions_content
    if ! exceptions_content=$(git show "${head_commit}:${EXCEPTIONS_PATH}" 2>/dev/null); then
        return
    fi

    local line exception_path reason
    while IFS= read -r line || [ -n "$line" ]; do
        line=${line%$'\r'}
        if [[ -z ${line//[[:space:]]/} || $line == \#* ]]; then
            continue
        fi

        read -r exception_path reason <<<"$line"
        if [ -z "$reason" ]; then
            exception_format_errors+=("사유가 없다: ${line}")
        elif [[ $exception_path == *[\*\?\[\]]* || $exception_path == */ ]]; then
            exception_format_errors+=("파일 하나의 정확한 경로만 쓸 수 있다: ${line}")
        else
            exception_reasons["$exception_path"]=$reason
        fi
    done <<<"$exceptions_content"
}

is_protected_path() {
    [[ $1 == .github/workflows/* || $1 == "$SCRIPT_PATH" ]]
}

content_without_imports() {
    git show "$1" | grep -Ev "$IMPORT_LINE_PATTERN" || true
}

differs_only_in_imports() {
    local file_path=$1
    [[ $file_path == *.kt ]] || return 1
    diff -q \
        <(content_without_imports "${merge_base}:${file_path}") \
        <(content_without_imports "${head_commit}:${file_path}") >/dev/null
}

check_frozen_test_file() {
    local status=$1
    local file_path=$2
    case "$status" in
        A)
            if [[ ! $file_path =~ $SHIM_PATH_PATTERN ]]; then
                add_violation "$file_path" "새 테스트 파일은 shim 전용 경로(${SHIM_DIRECTORY})의 .kt 파일만 추가할 수 있다"
            fi
            ;;
        D)
            add_violation "$file_path" "기존 테스트 파일을 삭제하거나 이름을 바꿨다"
            ;;
        *)
            if ! differs_only_in_imports "$file_path"; then
                add_violation "$file_path" "기존 테스트 파일에서 import 줄이 아닌 내용을 바꿨다"
            fi
            ;;
    esac
}

load_exceptions

changed_file_count=0
# 이름 변경을 삭제와 추가로 풀어서 본다. 옮겨진 테스트 파일이 기존 파일의 삭제로 잡혀야 한다.
while IFS= read -r -d '' status && IFS= read -r -d '' file_path; do
    changed_file_count=$((changed_file_count + 1))

    # 검사 스크립트와 워크플로는 예외 목록으로도 풀 수 없다.
    if is_protected_path "$file_path"; then
        add_violation "$file_path" "동결 대상 PR은 동결 검사 스크립트와 워크플로를 바꿀 수 없다"
        continue
    fi

    if [ "$freeze_mode" = test ] && [[ $file_path == src/test/* ]]; then
        frozen_area=test
    elif [ "$freeze_mode" = main ] && [[ $file_path == src/main/* ]]; then
        frozen_area=main
    else
        continue
    fi

    if [ -n "${exception_reasons[$file_path]:-}" ]; then
        exemptions+=("${file_path}: ${exception_reasons[$file_path]}")
        continue
    fi

    if [ "$frozen_area" = test ]; then
        check_frozen_test_file "$status" "$file_path"
    else
        add_violation "$file_path" "main 동결 중에 src/main 아래 파일을 바꿨다"
    fi
done < <(git diff --no-renames --name-status -z "$merge_base" "$head_commit")

if [ "$freeze_mode" = test ]; then
    echo "동결 규칙: 테스트 동결 (src/test의 기존 파일은 import 줄만 바꿀 수 있고, 새 파일은 ${SHIM_DIRECTORY} 아래에만 둔다)"
else
    echo "동결 규칙: main 동결 (src/main은 바꿀 수 없다)"
fi
echo "head 브랜치: ${head_branch}"
echo "비교 범위: ${merge_base}..${head_commit} (변경 파일 ${changed_file_count}개)"

echo "예외 적용: ${#exemptions[@]}개"
for exemption in "${exemptions[@]}"; do
    echo "  - ${exemption}"
done

if [ "${#exception_format_errors[@]}" -gt 0 ]; then
    echo "예외 목록(${EXCEPTIONS_PATH}) 형식 오류: ${#exception_format_errors[@]}개"
    for format_error in "${exception_format_errors[@]}"; do
        echo "  - ${format_error}"
    done
fi

echo "위반: ${#violations[@]}개"
for violation in "${violations[@]}"; do
    echo "  - ${violation}"
done

if [ "${#violations[@]}" -gt 0 ] || [ "${#exception_format_errors[@]}" -gt 0 ]; then
    exit 1
fi

echo "동결 검사 통과"
