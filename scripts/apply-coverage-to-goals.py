#!/usr/bin/env python3

r"""Update a file of coverage goals to match coverage files that a system test wrote.

Usage:
  scripts/apply-coverage-to-goals.py [--jdks VERSIONS] [--ci-log LOG] ... GOALS_FILE \\
    [JDK=COVERAGE_FILE ...]

GOALS_FILE is a file of coverage goals, such as
src/systemTest/resources/test-covgoals/JDKTest.covgoals.  The format of
coverage goals is documented at CoverageChecker.methods().

Each JDK=COVERAGE_FILE argument gives the method coverage of a system test when
run on a JDK version.  scripts/update-coverage-goals.sh creates a coverage file
for each JDK version and then runs this script; usually, run that script
instead of this one.  To create a coverage file yourself, run the system test
with the "randoop.method.coverage.file" system property set to an absolute file
name:

  ./gradlew systemTest --rerun --tests randoop.main.RandoopSystemTest.runJDKTest \\
    -PjdkTestVersion=17 -Drandoop.method.coverage.file=$PWD/build/jdk17.txt

Randoop and the tests that it generates run under the JDK of version
-PjdkTestVersion that Gradle's toolchain discovery finds, not under the "java"
command on the PATH.

--ci-log LOG gives the log of a CI job in which the system test failed because the
methods that it covers do not match GOALS_FILE.  Use it for a JDK version that is
not installed on your machine, such as 27.  The failure message in the log, which
begins "Expected methods not covered" or "Excluded methods that are covered", names
the goals file and lists each mismatched method with a goal for the JDK version that
the job used, as in "java7.util7.TreeMap.clear() include27".  This script uses each
message that names a file with the same base name as GOALS_FILE, and it reports an
error if LOG contains no such message.  It prints a warning if other output or the end
of LOG interrupts the message, because LOG might then omit some mismatched methods.
The message does not list a method that matches its goals, is ignored, or does not
exist on that JDK version, and this script does not change the action of such a method
on that version.  Therefore, the CI job must have tested the current contents of
GOALS_FILE.  If a JDK version also has a coverage file, this script uses the coverage
file and ignores the log's goals for that version.  You can give --ci-log more than
once.  If only some of the logs for a JDK version list a method, then the coverage of
the method differs among the CI jobs; this script uses the action from the logs that
list the method, and it prints a warning that suggests ignoring the method on that
version.  Give at least one --ci-log or JDK=COVERAGE_FILE argument.

--jdks VERSIONS is a comma-separated list of the JDK versions on which the
system tests run; default: 8,11,17,21,25,27.  For each method whose coverage
differs from its goals on some JDK version, this script rewrites the method's
goals, using as few lines as possible, so that on each of these versions:
 * a method that is ignored remains ignored,
 * on a version that has a coverage file, a method is included if it is
   covered and excluded if it is not,
 * on a version that has no coverage file but whose CI log lists the method, the
   method has the action that the log gives, and
 * on any other version, the goal is unchanged.
On other JDK versions, the goals can change.  Because a version that has no
coverage file and no CI log keeps its goal, a method's new goals can differ between that
version and a measured one, as in "exclude25-" when JDK 27 has neither.  For
each such method, this script prints a warning that names the nearest version
whose coverage file or CI log lists the method, so that you can
measure the other version or edit the goals by hand.  This script prints no such
warning when the method is ignored on either version.  A method's goals are
not rewritten if any of its lines has a comment; this script prints suggested
goals for such a method instead, along with the warnings for the suggested
goals.  The output file is sorted, so comment-only lines move to the
beginning of the file.

If, on one of these versions, any method in a coverage file has two goals of
the same scope (which CoverageChecker rejects), this script reports every such
method and exits with a nonzero status without changing GOALS_FILE.

For a test whose coverage goals are in RandoopSystemTest.java rather than in a
file, copy the goals to a file, run this script on it, and copy them back.
"""

import argparse
import re
import sys
from collections.abc import Collection
from pathlib import Path

from coverage_goals import DEFAULT_JDKS, GoalLine, GoalsFile, action_for, minimal_goals

# Matches a terminal color code, such as "\x1b[31m".
COLOR_CODE_RE = re.compile(r"\x1b\[[0-9;]*m")
# Matches the time with which Azure Pipelines and GitHub Actions begin each line of a
# log, such as "2026-12-22T20:42:02.0852945Z ".
TIMESTAMP_RE = re.compile(r"^\ufeff?\d{4}-\d\d-\d\dT[\d:.]+Z ?", re.MULTILINE)
# A regular expression for the complete header, including its newline, of a list of methods
# in a failure message of CoverageChecker.checkCoverage().  Group "file" is the goals file,
# such as "src/systemTest/resources/test-covgoals/JDKTest.covgoals".
MISMATCH_HEADER = (
    r"(?:Expected methods not covered|Excluded methods that are covered)"
    r" \(given lines adjust goals in\s+(?P<file>\S+)\):[ \t]*\r?\n"
)
# Matches the part of a failure message of CoverageChecker.checkCoverage() that lists the
# methods whose coverage does not match the goals.  Group "file" is as in MISMATCH_HEADER,
# and group "goals" is the following lines, each of which is a method and a goal, such as
# "  java7.util7.TreeMap.clear() include27".  Group "goals" is empty if other output or
# the end of the log interrupts the message before the first such line.
MISMATCH_RE = re.compile(
    MISMATCH_HEADER + r"(?P<goals>(?:[ \t]+\S.* (?:include|exclude)\d+[ \t]*\r?(?:\n|\Z))*)"
)
# Matches the start of the text that follows an uninterrupted match of MISMATCH_RE:  a
# blank line, a line of a stack trace, or the complete header of the other list in the same
# failure message.  An incomplete header does not match, because MISMATCH_RE does not match
# the list that it begins, so the log omits that list's methods.
MISMATCH_END_RE = re.compile(r"[ \t]*(?:\r?\n|at |" + MISMATCH_HEADER + ")")


def read_coverage(path: Path) -> dict[str, bool]:
    """Read a coverage file.

    Args:
        path: a coverage file, each of whose lines is "covered METHOD" or "uncovered METHOD"

    Returns:
        a map from each method to whether it is covered
    """
    result = {}
    for line in path.read_text().splitlines():
        status, _, method = line.partition(" ")
        if status not in ("covered", "uncovered") or not method.strip():
            sys.exit(f"{path}: bad line: {line}")
        result[method] = status == "covered"
    return result


def read_ci_log(
    path: Path, goals_file: Path, covered_jdks: Collection[int]
) -> dict[int, dict[str, str]]:
    """Return the actions that a CI log gives for the methods that do not match their goals.

    Exits with an error message if the log contains no failure message about
    `goals_file`, or if it gives two actions for one method on one JDK version that is
    not in `covered_jdks`.  Prints a warning if other output or the end of the log
    interrupts such a message.

    Args:
        path: the log of a CI job in which a system test failed because the methods that
            the test covers do not match the goals in `goals_file`
        goals_file: a file of coverage goals, of which only the base name is used
        covered_jdks: the JDK versions that have a coverage file, for which this function
            ignores the actions in the log

    Returns:
        a map from each JDK version that a failure message about `goals_file` mentions to
        a map from each method that the message lists to its action, "include" or
        "exclude"; the latter map is empty for a JDK version in `covered_jdks`
    """
    log = path.read_text(encoding="utf-8", errors="replace")
    log = TIMESTAMP_RE.sub("", COLOR_CODE_RE.sub("", log))
    result: dict[int, dict[str, str]] = {}
    for message in MISMATCH_RE.finditer(log):
        if Path(message["file"]).name != goals_file.name:
            continue
        for line in message["goals"].splitlines():
            goal_line = GoalLine.parse(line)
            goal = goal_line.goal
            actions = result.setdefault(goal.jdk, {})
            if goal.jdk in covered_jdks:
                continue
            if actions.setdefault(goal_line.method, goal.action) != goal.action:
                sys.exit(f"{path}: two actions for {goal_line.method} on JDK {goal.jdk}")
        if not MISMATCH_END_RE.match(log, message.end()):
            next_line = log[message.end() :].partition("\n")[0].strip()
            interruption = f"this line: {next_line}" if next_line else "the end of the log"
            print(
                f"{path}: warning: the log might omit some mismatched methods, because a"
                f" list of them is interrupted by {interruption}"
            )
    if not result:
        sys.exit(f"{path}: no test failure that adjusts goals in {goals_file.name}")
    return result


def nearest_measured(jdk: int, measured: list[int]) -> int:
    """Return the JDK version in `measured` that is nearest to `jdk`.

    Args:
        jdk: a JDK version
        measured: a non-empty list of JDK versions

    Returns:
        the version in `measured` that is nearest to `jdk`, or the
        later of two equally near versions
    """
    return min(measured, key=lambda other: (abs(other - jdk), -other))


def print_unmeasured_warnings(
    method: str,
    target: dict[int, str],
    coverage: dict[int, dict[str, bool]],
    ci_actions: dict[int, dict[str, str]],
) -> None:
    """Print a warning for each unmeasured JDK version whose action for `method` differs.

    For each JDK version in `target` that has no coverage file and no CI log, print a
    warning if the version keeps an action for `method` that differs from the action of
    the nearest version whose coverage file or CI log lists `method`.  Print no warning
    for a version on which `method` is ignored, nor when `method` is ignored on that
    nearest version.

    Args:
        method: a method, such as "java.lang.String.length()"
        target: a map from each JDK version to the new action for the method,
            such as "include", "exclude", or "ignore"
        coverage: a map from each JDK version that has a coverage file to a map
            from each method in that file to whether it is covered
        ci_actions: a map from each JDK version that has a CI log but no coverage file to
            a map from each method that the log lists to its action
    """
    # A CI log that does not list `method` does not determine its action:  the method might
    # match its goals on that JDK version, or it might not exist there.
    measured = [jdk for jdk in coverage if method in coverage[jdk]]
    measured += [jdk for jdk in ci_actions if method in ci_actions[jdk]]
    for jdk, action in target.items():
        if jdk in coverage or jdk in ci_actions or action == "ignore":
            continue
        nearest = nearest_measured(jdk, measured)
        if target[nearest] != "ignore" and action != target[nearest]:
            print(
                f"  warning: JDK {jdk} has no coverage file or CI log and keeps action"
                f" {action}, but JDK {nearest} has action {target[nearest]}"
            )


def print_disagreement_warnings(
    method: str, target: dict[int, str], ci_logs: dict[int, dict[Path, dict[str, str]]]
) -> None:
    """Print a warning for each JDK version on which only some CI logs list `method`.

    A CI log lists only each method that does not match its goals.  Therefore, if two CI
    jobs tested the same goals but only one of their logs lists `method`, then the coverage
    of `method` differs between the jobs, and neither "include" nor "exclude" satisfies both.
    Print no warning for a version on which `method` is ignored.

    Args:
        method: a method, such as "java.lang.String.length()"
        target: a map from each JDK version to the new action for the method,
            such as "include", "exclude", or "ignore"
        ci_logs: a map from each JDK version that has a CI log but no coverage file to a
            map from each of its logs to a map from each method that the log lists to its
            action
    """
    for jdk, actions_for_log in ci_logs.items():
        if target[jdk] == "ignore":
            continue
        listing = [str(log) for log, actions in actions_for_log.items() if method in actions]
        omitting = [str(log) for log, actions in actions_for_log.items() if method not in actions]
        if listing and omitting:
            print(
                f"{method}: warning: CI logs disagree on JDK {jdk}:"
                f" listed in {', '.join(listing)} but not in {', '.join(omitting)}."
                f"  Consider the goal ignore{jdk}."
            )


def main() -> None:
    """Update a file of coverage goals."""
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument("--jdks", default=DEFAULT_JDKS)
    parser.add_argument("--ci-log", action="append", default=[], type=Path, metavar="LOG")
    parser.add_argument("goals_file", type=Path)
    parser.add_argument("coverage", nargs="*", metavar="JDK=COVERAGE_FILE")
    # In some versions of Python, such as 3.10, parse_args() rejects a coverage argument that
    # is separated from the goals file by an option.
    args = parser.parse_intermixed_args()
    if not args.coverage and not args.ci_log:
        parser.error("give at least one --ci-log or JDK=COVERAGE_FILE argument")

    jdks = [int(jdk) for jdk in args.jdks.split(",")]
    coverage: dict[int, dict[str, bool]] = {}
    for arg in args.coverage:
        jdk, _, path = arg.partition("=")
        if not jdk.isdigit() or not path:
            sys.exit(f"bad argument, not JDK=COVERAGE_FILE: {arg}")
        if int(jdk) not in jdks:
            sys.exit(f"JDK {jdk} is not in --jdks {args.jdks}")
        coverage[int(jdk)] = read_coverage(Path(path))

    # A map from each JDK version that has a CI log but no coverage file to a map from each
    # method that the log lists to its action.
    ci_actions: dict[int, dict[str, str]] = {}
    # Like `ci_actions`, but with a separate map for each log.
    ci_logs: dict[int, dict[Path, dict[str, str]]] = {}
    for log in args.ci_log:
        for ci_jdk, actions in read_ci_log(log, args.goals_file, coverage).items():
            if ci_jdk not in jdks:
                sys.exit(f"{log}: JDK {ci_jdk} is not in --jdks {args.jdks}")
            if ci_jdk in coverage:
                print(f"{log}: ignoring its goals for JDK {ci_jdk}, which has a coverage file.")
                continue
            ci_logs.setdefault(ci_jdk, {})[log] = actions
            merged = ci_actions.setdefault(ci_jdk, {})
            for method, action in actions.items():
                if merged.setdefault(method, action) != action:
                    sys.exit(f"{log}: another log has a different action for {method}")

    try:
        contents = GoalsFile.read(args.goals_file)
    except ValueError as e:
        sys.exit(str(e))

    methods = sorted(set().union(*coverage.values(), *ci_actions.values()))
    old_actions_for_method: dict[str, dict[int, str]] = {}
    errors = []
    for method in methods:
        old_goals = [line.goal for line in contents.lines_for_method.get(method, [])]
        try:
            old_actions_for_method[method] = {jdk: action_for(old_goals, jdk) for jdk in jdks}
        except ValueError as e:
            errors.append(f"{args.goals_file}: {method}: {e}")
    if errors:
        sys.exit("\n".join(errors))

    new_lines = contents.comment_lines | {
        line.text for lines in contents.lines_for_method.values() for line in lines
    }
    for method in methods:
        old = contents.lines_for_method.get(method, [])
        old_goals = [line.goal for line in old]
        old_actions = old_actions_for_method[method]
        target = dict(old_actions)
        for jdk in jdks:
            if target[jdk] == "ignore":
                continue
            if method in coverage.get(jdk, {}):
                target[jdk] = "include" if coverage[jdk][method] else "exclude"
            else:
                target[jdk] = ci_actions.get(jdk, {}).get(method, target[jdk])
        print_disagreement_warnings(method, target, ci_logs)
        if target == old_actions:
            continue
        new_goals = minimal_goals(target)
        new = [f"{method} {goal}" for goal in new_goals]
        if any(line.has_comment for line in old):
            print(f"Not changing commented goals for {method}.  Suggested goals:")
            print("\n".join(f"  {line}" for line in new) if new else "  (none)")
            print_unmeasured_warnings(method, target, coverage, ci_actions)
            continue
        new_lines.difference_update(line.text for line in old)
        new_lines.update(new)
        print(f"{method}:")
        print(f"  old: {', '.join(str(goal) for goal in old_goals) or '(none)'}")
        print(f"  new: {', '.join(str(goal) for goal in new_goals) or '(none)'}")
        print_unmeasured_warnings(method, target, coverage, ci_actions)

    args.goals_file.write_text("".join(line + "\n" for line in sorted(new_lines)))


if __name__ == "__main__":
    main()
