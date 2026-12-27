import { Routes } from '@angular/router';
import { Benutzerverwaltung } from '../pages/benutzerverwaltung/benutzerverwaltung';
import { Dashboard } from '../pages/dashboard/dashboard';
import { LoginPage } from '../pages/login-page/login-page';
import { PasswortAendern } from '../pages/passwort-aendern/passwort-aendern';
import { PasswortWiederherstellen } from '../pages/passwort-wiederherstellen/passwort-wiederherstellen';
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
  {
    path: 'konto/erstes-passwort',
    component: PasswortWiederherstellen,
    data: { rueckkehr: true, einladung: true },
  },
  { path: 'passwort-vergessen', component: PasswortWiederherstellen },
  {
    path: 'passwort-zuruecksetzen',
    component: PasswortWiederherstellen,
    data: { rueckkehr: true },
  },
];
