import { InjectionToken } from '@angular/core';
import { createClient, type SupabaseClient } from '@supabase/supabase-js';

const supabaseUrl = 'http://localhost:8000';
const supabasePublishableKey = 'sb_publishable_Z1Bz7ncNHtnWYqXSARrrmm_XHXS71M6';

export const SUPABASE_CLIENT = new InjectionToken<SupabaseClient>('Supabase client', {
  providedIn: 'root',
  factory: () =>
    createClient(supabaseUrl, supabasePublishableKey, {
      auth: {
        flowType: 'pkce',
        persistSession: true,
        autoRefreshToken: true,
        detectSessionInUrl: false,
      },
    }),
});
