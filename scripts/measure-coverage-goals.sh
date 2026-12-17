#!/bin/bash

# Measures the method coverage of a system test on each JDK version on which
# CI runs it, and then runs update-coverage-goals.py to make the test's
# coverage goals match the measurements.  Use it when a change to Randoop
# changes which methods a system test covers, so that the test fails with a
# message such as "Excluded methods that are covered".
#
# Usage:
#   scripts/measure-coverage-goals.sh [--test TESTMETHOD] [--parallel N] [JDK ...]
#
#   --test TESTMETHOD  a test method in RandoopSystemTest that checks coverage
#                      against a file of goals, such as runJDKTest, whose goals
#                      are in src/systemTest/resources/test-covgoals/JDKTest.covgoals;
#                      default: runJDKTest
#   --parallel N       the most measurements to run at once; default: 3.  Each
#                      measurement is a separate Gradle build, and too many at
#                      once make Randoop time out, which changes its coverage.
#   JDK ...            the JDK versions to measure; default: every version that
#                      update-coverage-goals.py checks (DEFAULT_JDKS in
#                      coverage_goals.py)
#
# For each JDK version N, this script runs Randoop and the tests that it
# generates under the JDK whose home directory is the value of the environment
# variable JAVAN_HOME, such as JAVA17_HOME, or else /usr/lib/jvm/java-N-openjdk-*.
# This script skips a version that has no such JDK, and update-coverage-goals.py
# then leaves the goals of that version unchanged.  Gradle itself runs under
# the JDK of JAVA_HOME, or, if JAVA_HOME is not set, under the JDK of the
# `java` command on the PATH.
#
# This script measures the code of the commit HEAD, not uncommitted changes:
# it runs each measurement in a fresh worktree of HEAD, so that the Gradle
# builds can run at once.  It changes the goals file of the current working
# tree.  The worktrees, the coverage files, and the logs are under
# build/measure-coverage-goals/.

set -e
set -o pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
ROOT_DIR="$(dirname "${SCRIPT_DIR}")"

TEST_METHOD=runJDKTest
PARALLEL=3
while [ $# -gt 0 ]; do
  case "$1" in
    --test | --parallel)
      if [ $# -lt 2 ]; then
        echo "$0: $1 requires an argument" >&2
        exit 2
      fi
      if [ "$1" = --test ]; then
        TEST_METHOD="$2"
      else
        PARALLEL="$2"
      fi
      shift 2
      ;;
    -*)
      echo "$0: unrecognized option: $1" >&2
      exit 2
      ;;
    *)
      break
      ;;
  esac
done
if [[ ! "${PARALLEL}" =~ ^[1-9][0-9]*$ ]]; then
  echo "$0: bad --parallel, not a positive integer: ${PARALLEL}" >&2
  exit 2
fi
DEFAULT_JDKS="$(cd "${SCRIPT_DIR}" && python3 -c 'from coverage_goals import DEFAULT_JDKS; print(DEFAULT_JDKS)')"
if [ $# -eq 0 ]; then
  IFS=, read -r -a jdks <<< "${DEFAULT_JDKS}"
  set -- "${jdks[@]}"
fi
for jdk in "$@"; do
  # update-coverage-goals.py rejects a version that is not in DEFAULT_JDKS, so
  # reject it here, before any measurement.
  if [[ ",${DEFAULT_JDKS}," != *",${jdk},"* ]]; then
    echo "$0: bad JDK version ${jdk}, not one of ${DEFAULT_JDKS}" >&2
    exit 2
  fi
done

# Each measurement puts the bin/ directory of the measured JDK first on the
# PATH, and gradlew uses the `java` on the PATH if JAVA_HOME is not set.  The
# measured JDK can be too old to run Gradle, so make JAVA_HOME name the JDK
# that would otherwise run Gradle.
if [ -z "${JAVA_HOME}" ]; then
  if ! java_command="$(command -v java)"; then
    echo "$0: set JAVA_HOME, or put a java command on the PATH, to run Gradle." >&2
    exit 2
  fi
  JAVA_HOME="$(dirname "$(dirname "$(readlink -f "${java_command}")")")"
  export JAVA_HOME
fi

# The goals file of a test method such as runJDKTest is JDKTest.covgoals.
GOALS_FILE="${ROOT_DIR}/src/systemTest/resources/test-covgoals/${TEST_METHOD#run}.covgoals"
if [ ! -f "${GOALS_FILE}" ]; then
  echo "$0: ${TEST_METHOD} has no goals file ${GOALS_FILE}" >&2
  exit 2
fi

if [ -n "$(git -C "${ROOT_DIR}" status --porcelain --untracked-files=no -- src)" ]; then
  echo "$0: warning: this script measures HEAD, not the uncommitted changes under src/." >&2
fi

# Prints the home directory of JDK version $1, or nothing if there is none.
jdk_home() {
  local version="$1"
  local var="JAVA${version}_HOME"
  if [ -n "${!var}" ]; then
    echo "${!var}"
    return
  fi
  local dir
  for dir in /usr/lib/jvm/java-"${version}"-openjdk-*; do
    if [ -x "${dir}/bin/java" ]; then
      echo "${dir}"
      return
    fi
  done
}

OUT_DIR="${ROOT_DIR}/build/measure-coverage-goals/${TEST_METHOD}"
mkdir -p "${OUT_DIR}"
HEAD_COMMIT="$(git -C "${ROOT_DIR}" rev-parse HEAD)"

# Prints the worktree directory for JDK version $1.
worktree_dir() {
  echo "${OUT_DIR}/worktree-jdk$1"
}

# Removes the worktree for JDK version $1, if there is one.  Also unregisters a
# worktree whose directory is gone, as after `./gradlew clean`, so that
# `git worktree add` can reuse its path.
remove_worktree() {
  local worktree
  worktree="$(worktree_dir "$1")"
  if [ -e "${worktree}" ]; then
    git -C "${ROOT_DIR}" worktree remove --force "${worktree}" > /dev/null 2>&1 || rm -rf "${worktree}"
  fi
  git -C "${ROOT_DIR}" worktree prune
}

# Measures the coverage of TEST_METHOD on JDK version $1, whose home directory
# is $2, in the worktree for JDK version $1, writing ${OUT_DIR}/jdk$1.txt and
# ${OUT_DIR}/jdk$1.log.  A run whose coverage differs from the goals fails the
# test, so this ignores the exit status of Gradle.
measure() {
  local version="$1"
  local home="$2"
  local worktree
  worktree="$(worktree_dir "${version}")"
  PATH="${home}/bin:${PATH}" "${worktree}/gradlew" -p "${worktree}" systemTest --rerun \
    --tests "randoop.main.RandoopSystemTest.${TEST_METHOD}" \
    "-PjdkTestVersion=${version}" \
    "-Drandoop.method.coverage.file=${OUT_DIR}/jdk${version}.txt" > "${OUT_DIR}/jdk${version}.log" 2>&1 || true
}

# This loop runs every git command in the foreground, one at a time, so that
# no two git commands contend for the repository's lock files, and so that the
# user sees each git error.
MEASURED=()
for version in "$@"; do
  home="$(jdk_home "${version}")"
  if [ -z "${home}" ]; then
    echo "$0: skipping JDK ${version}: set JAVA${version}_HOME to measure it." >&2
    continue
  fi
  while [ "$(jobs -r -p | wc -l)" -ge "${PARALLEL}" ]; do
    wait -n || true
  done
  rm -f "${OUT_DIR}/jdk${version}.txt" "${OUT_DIR}/jdk${version}.log"
  if ! remove_worktree "${version}" \
    || ! git -C "${ROOT_DIR}" worktree add --quiet --detach "$(worktree_dir "${version}")" "${HEAD_COMMIT}"; then
    echo "$0: skipping JDK ${version}: cannot create the worktree $(worktree_dir "${version}")." >&2
    continue
  fi
  echo "Measuring ${TEST_METHOD} on JDK ${version} (${home}); log is in ${OUT_DIR}/jdk${version}.log"
  measure "${version}" "${home}" &
  MEASURED+=("${version}")
done
wait

for version in "${MEASURED[@]}"; do
  if ! remove_worktree "${version}"; then
    echo "$0: warning: cannot remove the worktree $(worktree_dir "${version}")." >&2
  fi
done

ARGS=()
for version in "${MEASURED[@]}"; do
  coverage_file="${OUT_DIR}/jdk${version}.txt"
  if [ -s "${coverage_file}" ]; then
    ARGS+=("${version}=${coverage_file}")
  else
    echo "$0: JDK ${version} recorded no coverage; see ${OUT_DIR}/jdk${version}.log" >&2
  fi
done
if [ ${#ARGS[@]} -eq 0 ]; then
  echo "$0: no run recorded coverage" >&2
  exit 1
fi

"${SCRIPT_DIR}/update-coverage-goals.py" "${GOALS_FILE}" "${ARGS[@]}"
