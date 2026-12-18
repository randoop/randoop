#!/usr/bin/env python3

r"""Update a file of coverage goals to match coverage files that a system test wrote.

Usage:
  scripts/apply-coverage-to-goals.py [--jdks VERSIONS] GOALS_FILE JDK=COVERAGE_FILE ...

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

--jdks VERSIONS is a comma-separated list of the JDK versions on which the
system tests run; default: 8,11,17,21,25,27.  For each method whose coverage
differs from its goals on some JDK version, this script rewrites the method's
goals, using as few lines as possible, so that on each of these versions:
 * a method that is ignored remains ignored,
 * on a version that has a coverage file, a method is included if it is
   covered and excluded if it is not, and
 * on a version that has no coverage file, the goal is unchanged.
On other JDK versions, the goals may change.  Because a version that has no
coverage file keeps its goal, a method's new goals can differ between that
version and a measured one, as in "exclude25-" when JDK 27 has no coverage
file.  For each such method, this script prints a warning that names the
nearest version whose coverage file lists the method, so that you can measure
the other version or edit the goals by hand.  This script prints no such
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
import sys
from pathlib import Path

from coverage_goals import DEFAULT_JDKS, GoalsFile, action_for, minimal_goals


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
    method: str, target: dict[int, str], coverage: dict[int, dict[str, bool]]
) -> None:
    """Print a warning for each unmeasured JDK version whose action for `method` differs.

    For each JDK version in `target` that has no coverage file, print a warning if
    the version keeps an action for `method` that differs from the action of the
    nearest version whose coverage file lists `method`.  Print no warning for a
    version on which `method` is ignored, nor when `method` is ignored on that
    nearest version.

    Args:
        method: a method, such as "java.lang.String.length()"
        target: a map from each JDK version to the new action for the method,
            such as "include", "exclude", or "ignore"
        coverage: a map from each JDK version that has a coverage file to a map
            from each method in that file to whether it is covered
    """
    measured = [jdk for jdk in coverage if method in coverage[jdk]]
    for jdk, action in target.items():
        if jdk in coverage or action == "ignore":
            continue
        nearest = nearest_measured(jdk, measured)
        if target[nearest] != "ignore" and action != target[nearest]:
            print(
                f"  warning: JDK {jdk} has no coverage file and keeps action"
                f" {action}, but JDK {nearest} has action {target[nearest]}"
            )


def main() -> None:
    """Update a file of coverage goals."""
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument("--jdks", default=DEFAULT_JDKS)
    parser.add_argument("goals_file", type=Path)
    parser.add_argument("coverage", nargs="+", metavar="JDK=COVERAGE_FILE")
    args = parser.parse_args()

    jdks = [int(jdk) for jdk in args.jdks.split(",")]
    coverage: dict[int, dict[str, bool]] = {}
    for arg in args.coverage:
        jdk, _, path = arg.partition("=")
        if not jdk.isdigit() or not path:
            sys.exit(f"bad argument, not JDK=COVERAGE_FILE: {arg}")
        if int(jdk) not in jdks:
            sys.exit(f"JDK {jdk} is not in --jdks {args.jdks}")
        coverage[int(jdk)] = read_coverage(Path(path))

    try:
        contents = GoalsFile.read(args.goals_file)
    except ValueError as e:
        sys.exit(str(e))

    methods = sorted(set().union(*(set(c) for c in coverage.values())))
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
            if target[jdk] != "ignore" and method in coverage.get(jdk, {}):
                target[jdk] = "include" if coverage[jdk][method] else "exclude"
        if target == old_actions:
            continue
        new_goals = minimal_goals(target)
        new = [f"{method} {goal}" for goal in new_goals]
        if any(line.has_comment for line in old):
            print(f"Not changing commented goals for {method}.  Suggested goals:")
            print("\n".join(f"  {line}" for line in new) if new else "  (none)")
            print_unmeasured_warnings(method, target, coverage)
            continue
        new_lines.difference_update(line.text for line in old)
        new_lines.update(new)
        print(f"{method}:")
        print(f"  old: {', '.join(str(goal) for goal in old_goals) or '(none)'}")
        print(f"  new: {', '.join(str(goal) for goal in new_goals) or '(none)'}")
        print_unmeasured_warnings(method, target, coverage)

    args.goals_file.write_text("".join(line + "\n" for line in sorted(new_lines)))


if __name__ == "__main__":
    main()
