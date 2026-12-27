import { InjectionToken } from '@angular/core';
import { createClient, type SupabaseClient } from '@supabase/supabase-js';

const supabaseUrl = 'http://localhost:8000';
const supabasePublishableKey = 'DEIN_SUPABASE_PUBLISHABLE_KEY';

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
