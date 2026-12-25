import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { useQueryClient } from '@tanstack/react-query';
import * as authApi from '../api/auth';
import {
  clearSession,
  setStoredToken,
  setUnauthorizedHandler,
} from '../api/client';
import type { User } from '../types';
import { AuthContext, type AuthContextValue } from './authContext';

export function AuthProvider({ children }: { children: ReactNode }) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState(true);

  const handleUnauthorized = useCallback(() => {
    clearSession();
    queryClient.clear();
    setUser(null);
    setLoading(false);
    navigate('/login', { replace: true });
  }, [navigate, queryClient]);

  useEffect(() => {
    setUnauthorizedHandler(handleUnauthorized);
    return () => setUnauthorizedHandler(null);
  }, [handleUnauthorized]);

  useEffect(() => {
    let cancelled = false;
    void (async () => {
      try {
        const me = await authApi.me(true);
        if (!cancelled) {
          setUser(me);
        }
      } catch {
        if (!cancelled) {
          clearSession();
          setUser(null);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  const login = useCallback(async (username: string, password: string) => {
    const result = await authApi.login({ username, password });
    queryClient.clear();
    setStoredToken(result.token);
    setLoading(false);
    setUser(result.user);
  }, [queryClient]);

  const logout = useCallback(async () => {
    try {
      await authApi.logout();
    } catch {
      // discard session locally regardless of server response
    } finally {
      clearSession();
      queryClient.clear();
      setUser(null);
      setLoading(false);
      navigate('/login', { replace: true });
    }
  }, [navigate, queryClient]);

  const updateSession = useCallback((nextToken: string, nextUser: User) => {
    setStoredToken(nextToken);
    setUser(nextUser);
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      isAuthenticated: !!user,
      isAdmin: user?.userLevel === 'ADMIN',
      loading,
      login,
      logout,
      updateSession,
    }),
    [user, loading, login, logout, updateSession],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
