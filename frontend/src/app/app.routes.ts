import { Routes } from '@angular/router';
import { Benutzerverwaltung } from '../pages/benutzerverwaltung/benutzerverwaltung';
import { Dashboard } from '../pages/dashboard/dashboard';
import { LoginPage } from '../pages/login-page/login-page';
import { PasswortAendern } from '../pages/passwort-aendern/passwort-aendern';
import { authGuard } from '../services/auth/auth-guard';
import { benutzerverwaltungGuard } from '../services/auth/benutzerverwaltung-guard';

export const routes: Routes = [
  { path: '', pathMatch: 'full', component: LoginPage },
  { path: 'dashboard', component: Dashboard, canActivate: [authGuard] },
  {
    path: 'administration/benutzer',
    component: Benutzerverwaltung,
    canActivate: [authGuard, benutzerverwaltungGuard],
  },
  { path: 'konto/passwort', component: PasswortAendern, canActivate: [authGuard] },
];
