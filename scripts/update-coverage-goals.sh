#!/bin/bash

# Updates the coverage goals of a system test, for every JDK.  Use it
# when a change to Randoop changes which methods a system test covers,
# so that the test fails with a message such as "Excluded methods that
# are covered".
#
# Usage:
#   scripts/update-coverage-goals.sh [--test TESTMETHOD] [--parallel N] [--allow-uncommitted] [--ci-log LOG] ... [JDK ...]
#
#   --test TESTMETHOD  a test method in RandoopSystemTest that checks coverage
#                      against a file of goals, such as runJDKTest, whose goals
#                      are in src/systemTest/resources/test-covgoals/JDKTest.covgoals;
#                      default: runJDKTest
#   --parallel N       the most measurements to run at once; default: 3.  Each
#                      measurement is a separate Gradle build, and too many at
#                      once make Randoop time out, which changes its coverage.
#   --allow-uncommitted  measure HEAD even if a file that affects the build has
#                      uncommitted changes
#   --ci-log LOG       the log of a CI job in which the test failed because its
#                      coverage does not match its goals.  Use it for a JDK version
#                      that is not installed on this machine, such as 27:  this
#                      script updates the goals of that version from the job's
#                      failure message.  The job must have tested the current goals.
#                      You can give this option more than once.  To use only CI logs,
#                      without measuring anything, run apply-coverage-to-goals.py.
#   JDK ...            the JDK versions to measure, as integers; default: every
#                      version that apply-coverage-to-goals.py checks
#                      (DEFAULT_JDKS in coverage_goals.py)
#
# Uses the JDK found in environment variable JAVAN_HOME, such as
# JAVA17_HOME, or else /usr/lib/jvm/java-N-openjdk-*.
# Gradle itself runs under the JDK of JAVA_HOME, or, if JAVA_HOME is not set,
# under the JDK of the `java` command on the PATH.
#
# This script measures the code of the commit HEAD; it errs or warns
# if there are uncommitted changes.  It changes the goals file of the
# current working tree.  The worktrees, the coverage files, and the
# logs are under build/update-coverage-goals/.

set -e
set -o pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
ROOT_DIR="$(dirname "${SCRIPT_DIR}")"

TEST_METHOD=runJDKTest
PARALLEL=3
ALLOW_UNCOMMITTED=false
CI_LOGS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --allow-uncommitted)
      ALLOW_UNCOMMITTED=true
      shift
      ;;
    --test | --parallel | --ci-log)
      if [ $# -lt 2 ]; then
        echo "$0: $1 requires an argument" >&2
        exit 2
      fi
      if [ "$1" = --test ]; then
        TEST_METHOD="$2"
      elif [ "$1" = --ci-log ]; then
        CI_LOGS+=("$2")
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
# The JDK versions to measure, without duplicates.  Two measurements of one
# version would share a worktree, a coverage file, and a log file.
VERSIONS=()
for jdk in "$@"; do
  # apply-coverage-to-goals.py rejects a version that is not in DEFAULT_JDKS, so
  # reject it here, before any measurement.
  if [[ ",${DEFAULT_JDKS}," != *",${jdk},"* ]]; then
    echo "$0: bad JDK version ${jdk}, not one of ${DEFAULT_JDKS}" >&2
    exit 2
  fi
  if [[ " ${VERSIONS[*]} " != *" ${jdk} "* ]]; then
    VERSIONS+=("${jdk}")
  fi
done

# The goals file of a test method such as runJDKTest is JDKTest.covgoals.
GOALS_FILE="${ROOT_DIR}/src/systemTest/resources/test-covgoals/${TEST_METHOD#run}.covgoals"
if [ ! -f "${GOALS_FILE}" ]; then
  echo "$0: ${TEST_METHOD} has no goals file ${GOALS_FILE}" >&2
  exit 2
fi

# apply-coverage-to-goals.py rejects a log that has no failure message that lists
# a goal for GOALS_FILE, so reject it here, before any measurement, which takes a
# long time.  The failure message contains, for example, "/JDKTest.covgoals):",
# and the next line is, for example, "  java7.util7.TreeMap.clear() include27".
# The second grep does not use -q, because with -q it could exit early, making the
# first grep fail with SIGPIPE.
for log in "${CI_LOGS[@]}"; do
  if ! grep -a -A 1 -F -e "$(basename "${GOALS_FILE}")):" -- "${log}" \
    | grep -a -E -e ' (include|exclude)[0-9]+' > /dev/null; then
    echo "$0: found no failure message that lists goals for $(basename "${GOALS_FILE}") in the CI log ${log}" >&2
    exit 2
  fi
done

# The measurement runs on HEAD, so it ignores each uncommitted change.  This
# script edits the goals files, so a change to one of them is expected.
EXCLUDE_GOALS=":(exclude)src/systemTest/resources/test-covgoals"
# The files and directories that affect the build and the test.
BUILD_PATHS=(src buildSrc covered-class replacecall gradle gradlew build.gradle.kts settings.gradle.kts)
build_changes="$(git -C "${ROOT_DIR}" status --short -- "${BUILD_PATHS[@]}" "${EXCLUDE_GOALS}")"
if [ -n "${build_changes}" ] && [ "${ALLOW_UNCOMMITTED}" = false ]; then
  echo "$0: this script measures HEAD, but these files have uncommitted changes:" >&2
  echo "${build_changes}" >&2
  echo "$0: commit them, or pass --allow-uncommitted to measure HEAD anyway." >&2
  exit 2
fi
all_changes="$(git -C "${ROOT_DIR}" status --short -- . "${EXCLUDE_GOALS}")"
if [ -n "${all_changes}" ]; then
  echo "$0: warning: this script measures HEAD, not the uncommitted changes:" >&2
  echo "${all_changes}" >&2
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

OUT_DIR="${ROOT_DIR}/build/update-coverage-goals/${TEST_METHOD}"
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
# test, so this ignores the exit status of Gradle.  The build selects the JDK
# that runs the test by its version, from the JDKs that Gradle's toolchain
# discovery finds; org.gradle.java.installations.paths adds $2 to them.  The
# build skips installCovgoalsMergeDriver, which writes the repository's shared
# git configuration, so that no two builds contend for its lock file.
measure() {
  local version="$1"
  local home="$2"
  local worktree
  worktree="$(worktree_dir "${version}")"
  "${worktree}/gradlew" -p "${worktree}" systemTest --rerun -x installCovgoalsMergeDriver \
    --tests "randoop.main.RandoopSystemTest.${TEST_METHOD}" \
    "-PjdkTestVersion=${version}" \
    "-Porg.gradle.java.installations.paths=${home}" \
    "-Drandoop.method.coverage.file=${OUT_DIR}/jdk${version}.txt" > "${OUT_DIR}/jdk${version}.log" 2>&1 || true
}

# Removes the worktree of each version in MEASURED, warning about each worktree
# that it cannot remove.
remove_measured_worktrees() {
  local version
  for version in "${MEASURED[@]}"; do
    if ! remove_worktree "${version}"; then
      echo "$0: warning: cannot remove the worktree $(worktree_dir "${version}")." >&2
    fi
  done
}

# Stops each measurement, removes its worktree, and exits with status $1.  Without job
# control, each background measurement ignores SIGINT, so a Ctrl-C would leave
# the Gradle builds running and their worktrees in place.  Stopping the Gradle
# client, which gradlew execs, makes the Gradle daemon cancel the build.
on_signal() {
  trap '' INT TERM
  local pid
  for pid in $(jobs -p); do
    pkill -TERM -P "${pid}" || true
    kill -TERM "${pid}" 2> /dev/null || true
  done
  wait || true
  remove_measured_worktrees
  exit "$1"
}

# This loop runs every git command in the foreground, one at a time, so that
# no two git commands contend for the repository's lock files, and so that the
# user sees each git error.
MEASURED=()
trap 'on_signal 130' INT
trap 'on_signal 143' TERM
for version in "${VERSIONS[@]}"; do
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
  MEASURED+=("${version}")
  echo "Measuring ${TEST_METHOD} on JDK ${version} (${home}); log is in ${OUT_DIR}/jdk${version}.log"
  measure "${version}" "${home}" &
done
wait
trap - INT TERM
remove_measured_worktrees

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

"${SCRIPT_DIR}/apply-coverage-to-goals.py" "${CI_LOGS[@]/#/--ci-log=}" "${GOALS_FILE}" "${ARGS[@]}"
