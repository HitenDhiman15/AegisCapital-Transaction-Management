import { Component, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { AccountService } from '../../services/account';

@Component({
  selector: 'app-accounts',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './accounts.html',
  styleUrl: './accounts.css'
})
export class AccountsComponent implements OnInit {

  account: any;

  constructor(private accountService: AccountService) {}

  ngOnInit(): void {
    this.accountService.getAccount(1).subscribe({
      next: (data) => {
        console.log(data);
        this.account = data;
      },
      error: (err) => {
        console.error(err);
      }
    });
  }
}