#!/usr/bin/env python3
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path


def find_tool(root, name):
    found = shutil.which(name)
    if found:
        return found
    candidate = root / "tools" / "jdk8u512-b09" / "bin" / name
    if candidate.exists():
        return str(candidate)
    raise RuntimeError("missing tool: " + name)


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    return text


def method_span(text, signature_regex):
    m = re.search(signature_regex, text)
    if not m:
        return None
    brace = text.find("{", m.end())
    if brace < 0:
        return None
    depth = 0
    i = brace
    while i < len(text):
        c = text[i]
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return (brace, i + 1)
        i += 1
    return None


def check_core_imports(root, failures):
    bad = []
    core = root / "src" / "core" / "java"
    for path in sorted(core.rglob("*.java")):
        for lineno, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            if re.search(r"\bnet\.minecraft\b", line):
                bad.append("%s:%d: %s" % (path.relative_to(root), lineno, line.strip()))
    if bad:
        failures.append("src/core has net.minecraft references: " + "; ".join(bad))
        print("FAIL  static core has zero net.minecraft imports")
    else:
        print("PASS  static core has zero net.minecraft imports")


GOAL_PROBE = r"""
import com.m3mo2.bwbot.api.*;
import com.m3mo2.bwbot.core.*;

public final class GoalReflectionProbe {
    public static void main(String[] args) throws Exception {
        Vec zero = new Vec(0, 64, 0);
        MapProfile map = new MapProfile("verify", zero, new Vec(4, 64, 4), new Vec(2, 64, 0),
                new Vec(-6, 64, 0), "north", new java.util.HashMap<String, Integer>(),
                java.util.Arrays.asList("wool"));
        Clock clock = new Clock() {
            public long tick() { return 0L; }
        };
        WorldView world = new WorldView() {
            public String blockId(int x, int y, int z) { return "air"; }
            public boolean isAir(int x, int y, int z) { return y >= 64; }
            public boolean canModify(int x, int y, int z) { return true; }
            public boolean isSolid(int x, int y, int z) { return false; }
        };
        SelfView self = new SelfView() {
            public double x() { return 0.0; }
            public double y() { return 64.0; }
            public double z() { return 0.0; }
            public float yaw() { return 0.0F; }
            public float pitch() { return 0.0F; }
            public float health() { return 20.0F; }
            public boolean onGround() { return true; }
            public boolean isSneaking() { return false; }
            public int selectedSlot() { return 0; }
        };
        InventoryView inv = new InventoryView() {
            public int count(String item) { return 0; }
            public int freeSlots() { return 36; }
            public String itemInSlot(int slot) { return null; }
        };
        Actions actions = new Actions() {
            public boolean aimAt(double x, double y, double z) { return true; }
            public boolean hold(String item) { return true; }
            public boolean stepToward(int x, int y, int z) { return true; }
            public boolean jump() { return true; }
            public boolean placeBlock(int x, int y, int z) { return true; }
            public boolean breakBlock(int x, int y, int z) { return true; }
            public boolean attack() { return true; }
            public boolean buy(String item) { return true; }
            public void releaseAll() { }
        };
        Blackboard bb = new Blackboard(clock, world, self, inv, actions, map);
        Class<?> goalClass = Class.forName("com.m3mo2.bwbot.core.Goal");
        Object[] values = goalClass.getEnumConstants();
        TaskFactory factory = new TaskFactory();
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            Goal goal = (Goal) values[i];
            Task task;
            try {
                task = factory.create(goal, bb);
            } catch (Throwable t) {
                System.err.println("FAIL goal " + goal + " threw " + t);
                System.exit(1);
                return;
            }
            if (task == null) {
                System.err.println("FAIL goal " + goal + " -> null task");
                System.exit(1);
                return;
            }
            checked++;
        }
        System.out.println("GOAL_PROBE_OK " + checked);
    }
}
"""


def check_goal_factory(root, failures):
    classes = root / "build" / "core" / "classes"
    if not classes.is_dir():
        failures.append("build/core/classes missing; run ./build-core.sh first")
        print("FAIL  static TaskFactory handles every Goal")
        return
    try:
        javac = find_tool(root, "javac")
        java = find_tool(root, "java")
        with tempfile.TemporaryDirectory(prefix="bwbot-verify-") as tmp:
            tmp_path = Path(tmp)
            source = tmp_path / "GoalReflectionProbe.java"
            source.write_text(GOAL_PROBE, encoding="utf-8")
            cp = str(classes)
            compile_result = subprocess.run(
                [javac, "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8",
                 "-Xlint:-options", "-cp", cp, "-d", str(tmp_path), str(source)],
                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
            if compile_result.returncode != 0:
                failures.append("goal reflection probe failed to compile: "
                                + compile_result.stdout.strip())
                print("FAIL  static TaskFactory handles every Goal")
                return
            run_result = subprocess.run(
                [java, "-cp", cp + ":" + str(tmp_path), "GoalReflectionProbe"],
                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
            out = run_result.stdout.strip()
            if run_result.returncode != 0 or not out.startswith("GOAL_PROBE_OK "):
                failures.append("goal reflection probe failed: " + out)
                print("FAIL  static TaskFactory handles every Goal")
                return
            count = out.split()[-1]
            print("PASS  static TaskFactory handles every Goal (" + count
                  + " enum values via reflection, non-null, no exception)")
    except Exception as exc:
        failures.append("goal reflection check error: " + str(exc))
        print("FAIL  static TaskFactory handles every Goal")


def check_actions_implemented(root, failures):
    actions_path = root / "src" / "core" / "java" / "com" / "m3mo2" / "bwbot" / "api" / "Actions.java"
    mc_actions_path = root / "src" / "main" / "java" / "com" / "m3mo2" / "bwbot" / "mc" / "McActions.java"
    actions_text = strip_comments(actions_path.read_text(encoding="utf-8"))
    mc_text = strip_comments(mc_actions_path.read_text(encoding="utf-8"))
    interface_methods = []
    for m in re.finditer(
            r"(?m)^\s*(?:(?:default|static|abstract|public)\s+)*"
            r"[\w<>\[\],.?]+\s+(\w+)\s*\(", actions_text):
        name = m.group(1)
        if name not in interface_methods:
            interface_methods.append(name)
    impl_methods = set()
    for m in re.finditer(
            r"(?m)^\s*(?:(?:public|protected|private)\s+)?(?:(?:static|final|synchronized)\s+)*"
            r"[\w<>\[\],.?]+\s+(\w+)\s*\(", mc_text):
        impl_methods.add(m.group(1))
    missing = [m for m in interface_methods if m not in impl_methods]
    if not interface_methods:
        failures.append("no methods parsed from Actions.java")
        print("FAIL  static every Actions method is implemented in McActions")
    elif missing:
        failures.append("Actions methods missing in McActions: " + ", ".join(missing))
        print("FAIL  static every Actions method is implemented in McActions")
    else:
        print("PASS  static every Actions method is implemented in McActions ("
              + str(len(interface_methods)) + " methods)")


def check_mc_adapter(root, failures):
    path = root / "src" / "main" / "java" / "com" / "m3mo2" / "bwbot" / "mc" / "McAdapter.java"
    raw = path.read_text(encoding="utf-8")
    code = strip_comments(raw)
    adapter_failures = []
    if re.search(r"\bSystem\s*\.\s*exit\s*\(", code):
        adapter_failures.append("calls System.exit")
    span = method_span(code, r"\bvoid\s+setEnabled\s*\([^)]*\)\s*\{")
    for m in re.finditer(r"\bbb\.enabled\s*=\s*false\b", code):
        pos = m.start()
        if span is None or not (span[0] <= pos < span[1]):
            line = code.count("\n", 0, pos) + 1
            adapter_failures.append("bb.enabled = false outside toggle path at line ~" + str(line))
    if adapter_failures:
        failures.append("McAdapter: " + "; ".join(adapter_failures))
        print("FAIL  static McAdapter never exits or disables bot on failure")
    else:
        print("PASS  static McAdapter never exits or disables bot on failure")

    if "bb.bedStatus = WorldModel.bedStatus(worldView, bb.bed);" not in code:
        failures.append("McAdapter does not refresh bb.bedStatus per tick")
        print("FAIL  static McAdapter locks our bed and refreshes bedStatus per tick")
    elif "if (bb.bed == null)" not in code or "bb.bedStatus != BedStatus.GONE" not in code:
        failures.append("McAdapter missing bed lock guard")
        print("FAIL  static McAdapter locks our bed and refreshes bedStatus per tick")
    else:
        print("PASS  static McAdapter locks our bed and refreshes bedStatus per tick")


def check_mc_actions_owned_keys(root, failures):
    path = root / "src" / "main" / "java" / "com" / "m3mo2" / "bwbot" / "mc" / "McActions.java"
    code = strip_comments(path.read_text(encoding="utf-8"))
    span = method_span(code, r"\bvoid\s+releaseKey\s*\([^)]*\)\s*\{")
    if span is None:
        failures.append("McActions.releaseKey not found")
        print("FAIL  static McActions releases only keys it owns")
        return
    body = code[span[0]:span[1]]
    if "!owned.remove(" in body and "KeyBinding.setKeyBindState" in body:
        print("PASS  static McActions releases only keys it owns")
    else:
        failures.append("McActions.releaseKey does not guard on owned keys")
        print("FAIL  static McActions releases only keys it owns")


def main():
    root = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path(__file__).resolve().parent.parent
    failures = []
    check_core_imports(root, failures)
    check_goal_factory(root, failures)
    check_actions_implemented(root, failures)
    check_mc_adapter(root, failures)
    check_mc_actions_owned_keys(root, failures)
    if failures:
        print("STATIC FAILED " + str(len(failures)) + " check(s)")
        sys.exit(1)
    print("STATIC ALL CHECKS PASSED")


if __name__ == "__main__":
    main()
