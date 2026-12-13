import { describe, it, expect } from "vitest";
import { parseTasks, findTaskByRaw, completeTaskLines, undoCompletionLines } from "../src";

function complete(content: string, raw: string, today = "2026-03-10") {
	const { flat, lines } = parseTasks(content);
	return completeTaskLines(lines, findTaskByRaw(flat, raw)!, today);
}

describe("completeTaskLines / undoCompletionLines", () => {
	it("ticks a plain task and undo restores the exact original line", () => {
		const content = ["# Tasks", "- [ ] Pay rent #home 📅 2026-03-09 ⏫", "    note", "- [ ] Other"].join("\n");
		const { lines, record } = complete(content, "- [ ] Pay rent #home 📅 2026-03-09 ⏫");
		expect(lines[1]).toBe("- [x] Pay rent #home 📅 2026-03-09 ⏫ ✅ 2026-03-10");
		expect(record.spawned).toBeNull();
		expect(undoCompletionLines(lines, record)!.join("\n")).toBe(content);
	});

	it("undoes a recurring completion, removing the spawned occurrence", () => {
		const content = ["- [ ] Bins 📅 2026-03-10 🔁 every week", "- [ ] Other"].join("\n");
		const { lines, record } = complete(content, "- [ ] Bins 📅 2026-03-10 🔁 every week");
		expect(lines).toEqual([
			"- [ ] Bins 📅 2026-03-17 🔁 every week",
			"- [x] Bins 📅 2026-03-10 🔁 every week ✅ 2026-03-10",
			"- [ ] Other",
		]);
		expect(undoCompletionLines(lines, record)!.join("\n")).toBe(content);
	});

	it("survives lines added elsewhere between tick and undo", () => {
		const content = "- [ ] A\n- [ ] B";
		const { lines, record } = complete(content, "- [ ] B");
		const edited = ["- [ ] New on top", ...lines];
		expect(undoCompletionLines(edited, record)).toEqual(["- [ ] New on top", "- [ ] A", "- [ ] B"]);
	});

	it("returns null when the completed line has gone", () => {
		const { record } = complete("- [ ] A", "- [ ] A");
		expect(undoCompletionLines(["- [ ] Something else"], record)).toBeNull();
	});
});
