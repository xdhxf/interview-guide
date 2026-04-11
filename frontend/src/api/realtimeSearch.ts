import { request } from './request';

export interface RealtimeSearchHit {
  title: string;
  url: string;
  snippet: string;
}

export interface RealtimeSearchSection {
  channel: string;
  label: string;
  searxQuery: string;
  hits: RealtimeSearchHit[];
}

export interface RealtimeSearchResponse {
  query: string;
  searchEnabled: boolean;
  searxConfigured: boolean;
  /** 后端能否访问 SearXNG（与「搜索引擎返回空」区分） */
  searxReachable: boolean;
  message: string;
  sections: RealtimeSearchSection[];
  fallbackLinks: RealtimeSearchHit[];
}

export const realtimeSearchApi = {
  async search(keyword: string): Promise<RealtimeSearchResponse> {
    return request.get<RealtimeSearchResponse>('/api/realtime-search', {
      params: { q: keyword },
      timeout: 45000,
    });
  },
};
