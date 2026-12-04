import { describe, expect, it } from "vitest";
import { emprise } from "@/components/carte/emprise";

describe("emprise", () => {
  it("rend null sans géométrie", () => {
    expect(emprise(null)).toBeNull();
    expect(emprise({ type: "FeatureCollection", features: [] })).toBeNull();
    expect(emprise({ type: "Feature", properties: {}, geometry: null as unknown as GeoJSON.Geometry })).toBeNull();
  });

  it("englobe points et polygones, y compris multi-anneaux", () => {
    const fc: GeoJSON.FeatureCollection = {
      type: "FeatureCollection",
      features: [
        { type: "Feature", properties: {}, geometry: { type: "Point", coordinates: [47.5, -18.9] } },
        { type: "Feature", properties: {}, geometry: { type: "MultiPolygon", coordinates: [[[[47.6, -18.95], [47.7, -18.95], [47.7, -18.85], [47.6, -18.85], [47.6, -18.95]]]] } },
      ],
    };
    expect(emprise(fc)).toEqual([[47.5, -18.95], [47.7, -18.85]]);
  });
});
