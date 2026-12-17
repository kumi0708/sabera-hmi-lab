import { expect, it } from "vitest";
import { nudgeDelta } from "../src/nudge.ts";

it.each([1, 8])("格子の移動方向と軸を確認する（%i px）", step => {
  expect(nudgeDelta("right", step)).toEqual([step, 0]);
  expect(nudgeDelta("down", step)).toEqual([0, step]);
  expect(nudgeDelta("left", step)).toEqual([-step, 0]);
  expect(nudgeDelta("up", step)).toEqual([0, -step]);
});
