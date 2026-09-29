import { describe, it, expect } from "vitest";
import { parseTasks, serializeTaskBlock, serializeTemplateSteps } from "../src/taskParser";

describe("serializeTemplateSteps", () => {
	const steps = [
		{ text: "Email", depth: 0 },
		{ text: "Write copy", depth: 1 },
		{ text: "Get sign-off", depth: 1 },
		{ text: "Action page", depth: 0 },
		{ text: "Build page", depth: 1 },
	];

	it("builds nested plain subtask lines", () => {
		expect(serializeTemplateSteps(steps, "")).toEqual([
			"    - [ ] Email",
			"        - [ ] Write copy",
			"        - [ ] Get sign-off",
			"    - [ ] Action page",
			"        - [ ] Build page",
		]);
	});

	it("drops blank steps and clamps depth jumps", () => {
		expect(
			serializeTemplateSteps(
				[
					{ text: "  ", depth: 0 },
					{ text: "A", depth: 3 },
					{ text: "B", depth: 5 },
				],
				""
			)
		).toEqual(["    - [ ] A", "        - [ ] B"]);
	});

	it("parses back as a tree under the new task, after its notes", () => {
		const block = [
			...serializeTaskBlock({ description: "Campaign", tags: ["#work"], due: "2026-10-20", priority: "high" }, "Brief"),
			...serializeTemplateSteps(steps, ""),
		];
		const { tasks } = parseTasks(block.join("\n"));
		expect(tasks).toHaveLength(1);
		expect(tasks[0].notes).toBe("Brief");
		expect(tasks[0].children.map((c) => c.description)).toEqual(["Email", "Action page"]);
		expect(tasks[0].children[0].children.map((c) => c.description)).toEqual(["Write copy", "Get sign-off"]);
	});
});
