// 東京周辺のサンプルPOIデータ（架空住所・研究目的）
export interface PoiItem {
  poiId: string;
  name: string;
  category: "station" | "museum" | "park" | "food" | "landmark";
  lat: number;
  lon: number;
  description: string;
}

export const DEMO_POIS: PoiItem[] = [
  { poiId: "p001", name: "新宿駅", category: "station", lat: 35.6896, lon: 139.7006, description: "JR・私鉄・地下鉄の乗換駅" },
  { poiId: "p002", name: "代々木公園", category: "park", lat: 35.6714, lon: 139.6947, description: "緑豊かな都市公園" },
  { poiId: "p003", name: "明治神宮外苑", category: "landmark", lat: 35.6762, lon: 139.7140, description: "歴史ある外苑" },
  { poiId: "p004", name: "東京都庁", category: "landmark", lat: 35.6895, lon: 139.6917, description: "東京都の行政庁舎" },
  { poiId: "p005", name: "東京国立博物館", category: "museum", lat: 35.7188, lon: 139.7764, description: "日本最大の博物館" },
  { poiId: "p006", name: "上野公園", category: "park", lat: 35.7148, lon: 139.7731, description: "美術館・動物園を含む公園" },
  { poiId: "p007", name: "渋谷スクランブル交差点", category: "landmark", lat: 35.6595, lon: 139.7004, description: "世界的に有名な交差点" },
  { poiId: "p008", name: "浅草寺", category: "landmark", lat: 35.7148, lon: 139.7967, description: "東京最古の寺院" },
];
