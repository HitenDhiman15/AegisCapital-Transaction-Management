import { Component } from '@angular/core';
import { AccountsComponent } from './components/accounts/accounts';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [AccountsComponent],
  templateUrl: './app.html',
  styleUrl: './app.css'
})
export class App {
}